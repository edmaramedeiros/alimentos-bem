package com.edmara.alimentos.raffle;

import com.edmara.alimentos.common.ConflictException;
import com.edmara.alimentos.common.ResourceNotFoundException;
import com.edmara.alimentos.raffle.dto.CreateRaffleRequest;
import com.edmara.alimentos.raffle.dto.RaffleDetailResponse;
import com.edmara.alimentos.raffle.dto.RaffleDrawResponse;
import com.edmara.alimentos.raffle.dto.RaffleParticipantResponse;
import com.edmara.alimentos.raffle.dto.RaffleSummaryResponse;
import com.edmara.alimentos.sale.SaleRepository;
import com.edmara.alimentos.sale.SaleStatus;
import com.edmara.alimentos.user.AppUser;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RaffleService {

    private static final ZoneId ZONE = ZoneId.of("America/Cuiaba");

    private final RaffleRepository raffleRepository;
    private final RaffleParticipantRepository participantRepository;
    private final RaffleDrawRepository drawRepository;
    private final SaleRepository saleRepository;
    private final SecureRandom random = new SecureRandom();

    public RaffleService(
        RaffleRepository raffleRepository,
        RaffleParticipantRepository participantRepository,
        RaffleDrawRepository drawRepository,
        SaleRepository saleRepository
    ) {
        this.raffleRepository = raffleRepository;
        this.participantRepository = participantRepository;
        this.drawRepository = drawRepository;
        this.saleRepository = saleRepository;
    }

    @Transactional(readOnly = true)
    public List<RaffleSummaryResponse> list() {
        return raffleRepository.findAllByOrderByStartDateDescCreatedAtDesc().stream().map(RaffleSummaryResponse::from).toList();
    }

    @Transactional
    public RaffleSummaryResponse create(CreateRaffleRequest request, AppUser currentUser) {
        if (request.endDate().isBefore(request.startDate())) {
            throw new IllegalArgumentException("A data final não pode ser anterior à data inicial");
        }
        Raffle raffle = new Raffle(request.name().trim(), request.startDate(), request.endDate(), request.couponValue(), currentUser);
        return RaffleSummaryResponse.from(raffleRepository.save(raffle));
    }

    @Transactional(readOnly = true)
    public RaffleDetailResponse detail(UUID raffleId) {
        Raffle raffle = findRaffle(raffleId);
        List<RaffleCouponCalculator.Participant> participants = participantsOf(raffle);
        List<RaffleDrawResponse> draws = drawRepository.findByRaffleId(raffleId).stream().map(RaffleDrawResponse::from).toList();
        return new RaffleDetailResponse(
            RaffleSummaryResponse.from(raffle),
            totalCoupons(participants),
            participants.stream().map(RaffleParticipantResponse::from).toList(),
            draws
        );
    }

    @Transactional
    public RaffleDrawResponse draw(UUID raffleId, AppUser currentUser) {
        Raffle raffle = raffleRepository.findByIdForUpdate(raffleId)
            .orElseThrow(() -> new ResourceNotFoundException("Sorteio não encontrado: " + raffleId));

        if (raffle.getCouponsGeneratedAt() == null) {
            freezeCoupons(raffle);
        }

        List<RaffleCouponCalculator.Participant> participants = participantsOf(raffle);
        int totalCoupons = totalCoupons(participants);
        if (totalCoupons == 0) {
            throw new ConflictException("Nenhum cliente atingiu o valor de um cupom nesse período");
        }

        Set<Integer> alreadyDrawn = new HashSet<>();
        drawRepository.findByRaffleId(raffleId).forEach(d -> alreadyDrawn.add(d.getCouponNumber()));
        int remaining = totalCoupons - alreadyDrawn.size();
        if (remaining <= 0) {
            throw new ConflictException("Todos os cupons desse sorteio já foram sorteados");
        }

        // Sorteia uniformemente entre os números de 1..totalCoupons que ainda não saíram.
        int position = random.nextInt(remaining);
        int couponNumber = 0;
        for (int n = 1; n <= totalCoupons; n++) {
            if (alreadyDrawn.contains(n)) {
                continue;
            }
            if (position == 0) {
                couponNumber = n;
                break;
            }
            position--;
        }

        RaffleCouponCalculator.Participant winner = ownerOf(participants, couponNumber);
        RaffleDraw draw = drawRepository.save(
            new RaffleDraw(raffle, couponNumber, winner.phone(), winner.customerName(), currentUser)
        );
        return RaffleDrawResponse.from(draw);
    }

    @Transactional
    public void delete(UUID raffleId) {
        Raffle raffle = findRaffle(raffleId);
        if (drawRepository.countByRaffleId(raffleId) > 0) {
            throw new ConflictException("Não é possível excluir um sorteio que já teve números sorteados");
        }
        raffleRepository.delete(raffle);
    }

    private Raffle findRaffle(UUID raffleId) {
        return raffleRepository.findById(raffleId)
            .orElseThrow(() -> new ResourceNotFoundException("Sorteio não encontrado: " + raffleId));
    }

    /** Lista congelada (depois do 1º sorteio) ou prévia calculada a partir das vendas atuais. */
    private List<RaffleCouponCalculator.Participant> participantsOf(Raffle raffle) {
        if (raffle.getCouponsGeneratedAt() != null) {
            return participantRepository.findByRaffleId(raffle.getId()).stream()
                .map(p -> new RaffleCouponCalculator.Participant(
                    p.getPhone(), p.getCustomerName(), p.getTotalAmount(), p.getFirstCoupon(), p.getLastCoupon()
                ))
                .toList();
        }
        return computeParticipants(raffle);
    }

    private List<RaffleCouponCalculator.Participant> computeParticipants(Raffle raffle) {
        Instant from = raffle.getStartDate().atStartOfDay(ZONE).toInstant();
        Instant to = raffle.getEndDate().plusDays(1).atStartOfDay(ZONE).toInstant();
        List<RaffleCouponCalculator.SaleInput> sales = saleRepository.findWithCustomerInPeriod(from, to, SaleStatus.CANCELLED)
            .stream()
            .map(s -> new RaffleCouponCalculator.SaleInput(
                s.getCustomer().getPhone(), s.getCustomer().getName(), s.getSaleDate(), s.getTotalAmount()
            ))
            .toList();
        return RaffleCouponCalculator.calculate(sales, raffle.getCouponValue());
    }

    private void freezeCoupons(Raffle raffle) {
        for (RaffleCouponCalculator.Participant p : computeParticipants(raffle)) {
            participantRepository.save(new RaffleParticipant(
                raffle, p.phone(), p.customerName(), p.totalAmount(), p.firstCoupon(), p.lastCoupon()
            ));
        }
        raffle.setCouponsGeneratedAt(Instant.now());
    }

    private static int totalCoupons(List<RaffleCouponCalculator.Participant> participants) {
        return participants.isEmpty() ? 0 : participants.get(participants.size() - 1).lastCoupon();
    }

    private static RaffleCouponCalculator.Participant ownerOf(List<RaffleCouponCalculator.Participant> participants, int coupon) {
        return participants.stream()
            .filter(p -> coupon >= p.firstCoupon() && coupon <= p.lastCoupon())
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("Cupom " + coupon + " sem participante"));
    }
}
