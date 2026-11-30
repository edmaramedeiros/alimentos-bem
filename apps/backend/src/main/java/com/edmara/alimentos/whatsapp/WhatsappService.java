package com.edmara.alimentos.whatsapp;

import com.edmara.alimentos.common.ResourceNotFoundException;
import com.edmara.alimentos.common.ServiceUnavailableException;
import com.edmara.alimentos.customer.Customer;
import com.edmara.alimentos.customer.CustomerRepository;
import com.edmara.alimentos.customer.dto.CustomerResponse;
import com.edmara.alimentos.user.AppUser;
import com.edmara.alimentos.user.Role;
import com.edmara.alimentos.whatsapp.dto.BroadcastRecipientResponse;
import com.edmara.alimentos.whatsapp.dto.BroadcastResponse;
import com.edmara.alimentos.whatsapp.dto.CreateBroadcastRequest;
import com.edmara.alimentos.whatsapp.dto.SetWhatsappDailyLimitRequest;
import com.edmara.alimentos.whatsapp.dto.WhatsappDailyLimitResponse;
import java.text.Normalizer;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class WhatsappService {

    // WhatsApp aceita anexos de imagem/documento com folga acima disso; usamos um teto
    // conservador para nao deixar o corpo da requisicao (base64 infla ~33%) crescer demais.
    private static final int MAX_ATTACHMENT_BYTES = 8 * 1024 * 1024;

    private final WhatsappBroadcastRepository broadcastRepository;
    private final WhatsappBroadcastRecipientRepository recipientRepository;
    private final WhatsappDailyLimitConfigRepository dailyLimitConfigRepository;
    private final CustomerRepository customerRepository;
    private final RestClient internalRestClient;
    private final String internalApiKey;

    public WhatsappService(
        WhatsappBroadcastRepository broadcastRepository,
        WhatsappBroadcastRecipientRepository recipientRepository,
        WhatsappDailyLimitConfigRepository dailyLimitConfigRepository,
        CustomerRepository customerRepository,
        @Value("${app.whatsapp.service-url}") String whatsappServiceUrl,
        @Value("${app.whatsapp.api-key}") String internalApiKey
    ) {
        this.broadcastRepository = broadcastRepository;
        this.recipientRepository = recipientRepository;
        this.dailyLimitConfigRepository = dailyLimitConfigRepository;
        this.customerRepository = customerRepository;
        this.internalApiKey = internalApiKey;

        // O whatsapp-service roda no plano free do Render e hiberna após ociosidade;
        // acordá-lo (reconectar a sessão Baileys) pode levar dezenas de segundos, por
        // isso o timeout generoso — sem ele, a própria ação de "acordar o serviço"
        // falha antes de dar tempo do serviço voltar a responder.
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(45_000);
        requestFactory.setReadTimeout(45_000);
        this.internalRestClient = RestClient.builder().baseUrl(whatsappServiceUrl).requestFactory(requestFactory).build();
    }

    @Transactional(readOnly = true)
    public List<CustomerResponse> previewRecipients(String cityFilter, String nameFilter, AppUser currentUser) {
        return matchingCustomers(cityFilter, nameFilter, currentUser).stream().map(CustomerResponse::from).toList();
    }

    @Transactional
    public BroadcastResponse create(CreateBroadcastRequest request, AppUser currentUser) {
        List<Customer> customers = matchingCustomers(request.cityFilter(), request.nameFilter(), currentUser);
        if (customers.isEmpty()) {
            throw new IllegalArgumentException(
                "Nenhum cliente encontrado com esses filtros que tenha telefone e aceite receber mensagens no WhatsApp"
            );
        }

        WhatsappBroadcast broadcast = new WhatsappBroadcast(request.message(), currentUser);
        broadcast.setCityFilter(blankToNull(request.cityFilter()));
        broadcast.setNameFilter(blankToNull(request.nameFilter()));
        broadcast.setDelaySeconds(request.delaySeconds());

        if (StringUtils.hasText(request.attachmentBase64())) {
            byte[] data = decodeAttachment(request.attachmentBase64());
            broadcast.setAttachmentData(data);
            broadcast.setAttachmentFileName(request.attachmentFileName());
            broadcast.setAttachmentMimeType(request.attachmentMimeType());
        }

        for (Customer customer : customers) {
            broadcast.addRecipient(new WhatsappBroadcastRecipient(customer, customer.getName(), customer.getPhone()));
        }

        return BroadcastResponse.from(broadcastRepository.save(broadcast));
    }

    @Transactional(readOnly = true)
    public List<BroadcastResponse> list(AppUser currentUser) {
        // Consulta agregada única: evita carregar o anexo de cada campanha e todos
        // os destinatários só para contar enviados/falhos (deixava a tela lenta).
        List<BroadcastSummary> broadcasts = currentUser.getRole() == Role.ADMIN
            ? broadcastRepository.findAllSummaries()
            : broadcastRepository.findSummariesByCreatedBy(currentUser.getId());
        return broadcasts.stream().map(BroadcastResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public BroadcastResponse getById(UUID id, AppUser currentUser) {
        WhatsappBroadcast broadcast = findBroadcast(id);
        assertOwnership(broadcast, currentUser);
        return BroadcastResponse.from(broadcast);
    }

    @Transactional(readOnly = true)
    public List<BroadcastRecipientResponse> listRecipients(UUID id, AppUser currentUser) {
        WhatsappBroadcast broadcast = findBroadcast(id);
        assertOwnership(broadcast, currentUser);
        return recipientRepository.findByBroadcast_IdOrderByCreatedAtAsc(id).stream()
            .map(BroadcastRecipientResponse::from)
            .toList();
    }

    @Transactional
    public BroadcastRecipientResponse resendRecipient(UUID broadcastId, UUID recipientId, AppUser currentUser) {
        WhatsappBroadcast broadcast = findBroadcast(broadcastId);
        assertOwnership(broadcast, currentUser);
        WhatsappBroadcastRecipient recipient = findRecipient(broadcastId, recipientId);

        recipient.setStatus(RecipientStatus.QUEUED);
        recipient.setErrorMessage(null);
        recipient.setSentAt(null);

        // Campanha já finalizada (ou que falhou por completo) precisa voltar pra
        // QUEUED, senão o worker nunca mais olha pra ela mesmo com um destinatário
        // marcado pra reenvio.
        if (broadcast.getStatus() == BroadcastStatus.DONE || broadcast.getStatus() == BroadcastStatus.FAILED) {
            broadcast.setStatus(BroadcastStatus.QUEUED);
        }

        return BroadcastRecipientResponse.from(recipient);
    }

    @Transactional
    public BroadcastRecipientResponse removeRecipient(UUID broadcastId, UUID recipientId, AppUser currentUser) {
        WhatsappBroadcast broadcast = findBroadcast(broadcastId);
        assertOwnership(broadcast, currentUser);
        WhatsappBroadcastRecipient recipient = findRecipient(broadcastId, recipientId);

        if (recipient.getStatus() == RecipientStatus.SENT) {
            throw new IllegalArgumentException("Não é possível remover um destinatário que já recebeu a mensagem");
        }

        recipient.setStatus(RecipientStatus.CANCELLED);
        recipient.setErrorMessage(null);

        return BroadcastRecipientResponse.from(recipient);
    }

    private WhatsappBroadcastRecipient findRecipient(UUID broadcastId, UUID recipientId) {
        return recipientRepository.findById(recipientId)
            .filter(r -> r.getBroadcast().getId().equals(broadcastId))
            .orElseThrow(() -> new ResourceNotFoundException("Destinatário não encontrado: " + recipientId));
    }

    @Transactional
    public BroadcastResponse pauseCampaign(UUID broadcastId, AppUser currentUser) {
        WhatsappBroadcast broadcast = findBroadcast(broadcastId);
        assertOwnership(broadcast, currentUser);

        if (broadcast.getStatus() == BroadcastStatus.DONE || broadcast.getStatus() == BroadcastStatus.FAILED) {
            throw new IllegalArgumentException("Não é possível pausar uma campanha já concluída");
        }

        // Se estiver SENDING, o worker reconfere esse status antes de cada envio e
        // para assim que perceber a mudança (não espera terminar o lote inteiro).
        broadcast.setStatus(BroadcastStatus.PAUSED);
        return BroadcastResponse.from(broadcast);
    }

    @Transactional
    public BroadcastResponse resumeCampaign(UUID broadcastId, AppUser currentUser) {
        WhatsappBroadcast broadcast = findBroadcast(broadcastId);
        assertOwnership(broadcast, currentUser);

        if (broadcast.getStatus() != BroadcastStatus.PAUSED) {
            throw new IllegalArgumentException("Esta campanha não está pausada");
        }

        broadcast.setStatus(BroadcastStatus.QUEUED);
        return BroadcastResponse.from(broadcast);
    }

    @Transactional(readOnly = true)
    public WhatsappDailyLimitResponse getDailyLimit() {
        return dailyLimitConfigRepository.findFirstByOrderByCreatedAtAsc()
            .map(WhatsappDailyLimitResponse::from)
            .orElseGet(WhatsappDailyLimitResponse::empty);
    }

    @Transactional
    public WhatsappDailyLimitResponse setDailyLimit(SetWhatsappDailyLimitRequest request, AppUser currentUser) {
        WhatsappDailyLimitConfig config = dailyLimitConfigRepository.findFirstByOrderByCreatedAtAsc().orElse(null);
        if (config == null) {
            config = new WhatsappDailyLimitConfig(request.dailyContactLimit(), currentUser);
        } else {
            config.setDailyContactLimit(request.dailyContactLimit());
            config.setUpdatedBy(currentUser);
        }
        return WhatsappDailyLimitResponse.from(dailyLimitConfigRepository.saveAndFlush(config));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> sessionStatus(AppUser currentUser) {
        return callInternalService(() -> internalRestClient.get()
            .uri("/internal/session/{vendedorId}/status", currentUser.getId())
            .header("X-Internal-Api-Key", internalApiKey)
            .retrieve()
            .body(Map.class));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> sessionQr(AppUser currentUser) {
        return callInternalService(() -> internalRestClient.get()
            .uri("/internal/session/{vendedorId}/qr", currentUser.getId())
            .header("X-Internal-Api-Key", internalApiKey)
            .retrieve()
            .body(Map.class));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> disconnectSession(AppUser currentUser) {
        return callInternalService(() -> internalRestClient.post()
            .uri("/internal/session/{vendedorId}/logout", currentUser.getId())
            .header("X-Internal-Api-Key", internalApiKey)
            .retrieve()
            .body(Map.class));
    }

    private Map<String, Object> callInternalService(Supplier<Map<String, Object>> call) {
        try {
            return call.get();
        } catch (RestClientException e) {
            throw new ServiceUnavailableException(
                "O serviço de WhatsApp está indisponível ou acordando após um período de inatividade. "
                    + "Aguarde um instante e tente novamente."
            );
        }
    }

    private List<Customer> matchingCustomers(String cityFilter, String nameFilter, AppUser currentUser) {
        String normalizedCity = StringUtils.hasText(cityFilter) ? normalizeForSearch(cityFilter) : null;
        String normalizedName = StringUtils.hasText(nameFilter) ? normalizeForSearch(nameFilter) : null;

        // Cada vendedora manda pelo proprio numero, entao so pode alcancar os proprios
        // clientes (mesma regra de posse usada em vendas e cadastro de clientes).
        // O admin alcanca todos, exceto quando filtra por municipio: ai fica so com os proprios.
        List<Customer> candidates = currentUser.getRole() == Role.ADMIN && normalizedCity == null
            ? customerRepository.findByWhatsappOptInTrueAndActiveTrue()
            : customerRepository.findByOwnerVendedor_IdAndWhatsappOptInTrueAndActiveTrue(currentUser.getId());
        return candidates.stream()
            .filter(c -> StringUtils.hasText(c.getPhone()))
            .filter(c -> normalizedCity == null || (c.getCity() != null && normalizeForSearch(c.getCity()).contains(normalizedCity)))
            .filter(c -> normalizedName == null || normalizeForSearch(c.getName()).contains(normalizedName))
            .toList();
    }

    // Cada vendedora digita o municipio do seu jeito ("São José" x "Sao Jose"), entao a
    // busca ignora acentos, maiusculas e espacos repetidos.
    private String normalizeForSearch(String value) {
        String withoutAccents = Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return withoutAccents.trim().replaceAll("\\s+", " ").toLowerCase();
    }

    private byte[] decodeAttachment(String base64) {
        byte[] data;
        try {
            data = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Anexo inválido");
        }
        if (data.length > MAX_ATTACHMENT_BYTES) {
            throw new IllegalArgumentException("Anexo muito grande (máximo 8 MB)");
        }
        return data;
    }

    private String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private void assertOwnership(WhatsappBroadcast broadcast, AppUser currentUser) {
        boolean isOwner = broadcast.getCreatedBy().getId().equals(currentUser.getId());
        if (currentUser.getRole() != Role.ADMIN && !isOwner) {
            throw new AccessDeniedException("Você não tem permissão para acessar esta campanha");
        }
    }

    private WhatsappBroadcast findBroadcast(UUID id) {
        return broadcastRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Campanha não encontrada: " + id));
    }
}
