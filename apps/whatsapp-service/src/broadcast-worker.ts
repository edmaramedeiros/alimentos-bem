import pino from "pino";
import { pool } from "./db.js";
import { getStatus, sendCampaignMessage } from "./whatsapp.js";

const logger = pino({ level: process.env.LOG_LEVEL ?? "warn" });

const POLL_INTERVAL_MS = 15_000;
// Vendedoras com uma fila de envio rodando agora. Cada vendedora envia pelo próprio
// número, então as filas de vendedoras diferentes rodam em paralelo; já as campanhas
// de uma mesma vendedora saem uma de cada vez, respeitando o intervalo entre mensagens.
const activeSellers = new Set<string>();

type BroadcastRow = {
  id: string;
  created_by: string;
  message: string;
  attachment_data: Buffer | null;
  attachment_file_name: string | null;
  attachment_mime_type: string | null;
  delay_seconds: number;
};

type RecipientRow = {
  id: string;
  phone: string;
  customer_name: string;
  customer_id: string;
};

// Igual a mala direta do Word: {{nome}} na mensagem vira o primeiro nome do
// cliente na hora do envio (tolera espaços e maiúsculas/minúsculas: {{ Nome }}).
const NAME_PLACEHOLDER = /\{\{\s*nome\s*\}\}/gi;

function personalizeMessage(message: string, customerName: string): string {
  const firstName = customerName.trim().split(/\s+/)[0] ?? customerName;
  return message.replace(NAME_PLACEHOLDER, firstName);
}

// Campanhas só podem ser enviadas em horário comercial (segunda a sexta, 07h-17h,
// fuso de Cuiabá) para não incomodar clientes fora de hora. Fora da janela, o
// worker simplesmente não processa nada nesse ciclo - a campanha continua QUEUED
// e retoma sozinha assim que a janela reabrir.
const SEND_TIMEZONE = "America/Cuiaba";
const SEND_WINDOW_START_HOUR = 7;
const SEND_WINDOW_END_HOUR = 17;

// Meia-noite local (America/Cuiaba) de hoje, em UTC. O Brasil não observa mais
// horário de verão desde 2019, então Cuiabá é sempre UTC-4 - meia-noite local
// é sempre 04:00 UTC do mesmo dia civil.
function startOfTodayLocal(date: Date = new Date()): Date {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: SEND_TIMEZONE,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(date);

  const year = Number(parts.find((p) => p.type === "year")?.value);
  const month = Number(parts.find((p) => p.type === "month")?.value);
  const day = Number(parts.find((p) => p.type === "day")?.value);

  return new Date(Date.UTC(year, month - 1, day, 4, 0, 0));
}

function isWithinSendingWindow(date: Date = new Date()): boolean {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: SEND_TIMEZONE,
    weekday: "short",
    hour: "numeric",
    hourCycle: "h23",
  }).formatToParts(date);

  const weekday = parts.find((p) => p.type === "weekday")?.value;
  const hour = Number(parts.find((p) => p.type === "hour")?.value);

  const isWeekday = weekday !== undefined && weekday !== "Sat" && weekday !== "Sun";
  const isWithinHours = hour >= SEND_WINDOW_START_HOUR && hour < SEND_WINDOW_END_HOUR;

  return isWeekday && isWithinHours;
}

// Limite diário de contatos NOVOS por vendedor (configurável pelo admin); null = sem limite.
// Um contato que já recebeu mensagem hoje não conta de novo, então pode ser enviado mesmo
// com o limite já batido - só bloqueia o primeiro envio do dia pra um contato ainda não tocado.
async function getDailyContactLimit(): Promise<number | null> {
  const { rows } = await pool.query<{ daily_contact_limit: number }>(
    "SELECT daily_contact_limit FROM whatsapp_daily_limit_config ORDER BY created_at ASC LIMIT 1"
  );
  return rows.length > 0 ? rows[0].daily_contact_limit : null;
}

async function getCustomersAlreadySentToday(vendedorId: string): Promise<Set<string>> {
  const { rows } = await pool.query<{ customer_id: string }>(
    `SELECT DISTINCT wbr.customer_id
     FROM whatsapp_broadcast_recipient wbr
     JOIN whatsapp_broadcast wb ON wb.id = wbr.broadcast_id
     WHERE wb.created_by = $1 AND wbr.status = 'SENT' AND wbr.sent_at >= $2`,
    [vendedorId, startOfTodayLocal()]
  );
  return new Set(rows.map((r) => r.customer_id));
}

// A cada ciclo, inicia a fila de cada vendedora que tem campanha na fila, está
// conectada e ainda não está enviando. Vendedora desconectada é só pulada - não
// trava mais as campanhas das outras.
async function dispatchQueuedBroadcasts(): Promise<void> {
  if (!isWithinSendingWindow()) return;

  const { rows } = await pool.query<{ created_by: string }>(
    "SELECT DISTINCT created_by FROM whatsapp_broadcast WHERE status = 'QUEUED'"
  );

  for (const { created_by: vendedorId } of rows) {
    if (activeSellers.has(vendedorId)) continue;
    // Ainda nao conectada: espera o proximo ciclo em vez de falhar as campanhas.
    if (!getStatus(vendedorId).connected) continue;

    activeSellers.add(vendedorId);
    runSellerQueue(vendedorId)
      .catch((err) => logger.error(err, `Erro na fila de campanhas da vendedora ${vendedorId}`))
      .finally(() => activeSellers.delete(vendedorId));
  }
}

// Percorre todas as campanhas na fila da vendedora, da mais antiga para a mais nova.
// Uma campanha que não consegue avançar (ex.: só restam contatos novos e o limite
// diário já foi batido) volta pra fila, mas não impede que as seguintes - que podem
// ter contatos já tocados hoje - sejam processadas na mesma rodada.
async function runSellerQueue(vendedorId: string): Promise<void> {
  const { rows: broadcasts } = await pool.query<{ id: string }>(
    "SELECT id FROM whatsapp_broadcast WHERE status = 'QUEUED' AND created_by = $1 ORDER BY created_at ASC",
    [vendedorId]
  );

  for (const { id } of broadcasts) {
    if (!getStatus(vendedorId).connected) return;
    if (!isWithinSendingWindow()) return;
    await processBroadcast(id);
  }
}

async function processBroadcast(broadcastId: string): Promise<void> {
  // Marca como SENDING só se ainda estiver QUEUED (pode ter sido pausada desde a
  // listagem) e já traz os dados da campanha, inclusive o anexo.
  const { rows: claimed } = await pool.query<BroadcastRow>(
    `UPDATE whatsapp_broadcast SET status = 'SENDING', updated_at = now()
     WHERE id = $1 AND status = 'QUEUED'
     RETURNING id, created_by, message, attachment_data, attachment_file_name, attachment_mime_type, delay_seconds`,
    [broadcastId]
  );
  if (claimed.length === 0) return;

  const broadcast = claimed[0];
  const vendedorId = broadcast.created_by;

  try {
    const { rows: recipients } = await pool.query<RecipientRow>(
      `SELECT id, phone, customer_name, customer_id FROM whatsapp_broadcast_recipient WHERE broadcast_id = $1 AND status = 'QUEUED' ORDER BY created_at ASC`,
      [broadcast.id]
    );

    const dailyLimit = await getDailyContactLimit();
    const customersSentToday = await getCustomersAlreadySentToday(vendedorId);

    const attachment =
      broadcast.attachment_data && broadcast.attachment_file_name && broadcast.attachment_mime_type
        ? {
            data: broadcast.attachment_data,
            fileName: broadcast.attachment_file_name,
            mimeType: broadcast.attachment_mime_type,
          }
        : undefined;

    for (const recipient of recipients) {
      // Se a conexao cair, ou a janela de horario comercial fechar, no meio do
      // envio, para por aqui; o restante continua QUEUED e sera retomado no
      // proximo ciclo de polling.
      if (!getStatus(vendedorId).connected) break;
      if (!isWithinSendingWindow()) break;

      // Contato novo (ainda não tocado hoje por essa vendedora) além do limite diário
      // configurado: pula sem gastar o "slot" de ninguém - fica QUEUED pro próximo dia.
      // Contato que já recebeu mensagem hoje nunca é bloqueado por esse limite.
      const isNewContactToday = !customersSentToday.has(recipient.customer_id);
      if (isNewContactToday && dailyLimit !== null && customersSentToday.size >= dailyLimit) {
        continue;
      }

      // Campanha pode ter sido pausada pelo usuário desde que esse lote foi
      // carregado - reconfere a cada destinatário pra parar assim que perceber,
      // em vez de só no fim do lote inteiro.
      const { rows: broadcastStatusRows } = await pool.query<{ status: string }>(
        "SELECT status FROM whatsapp_broadcast WHERE id = $1",
        [broadcast.id]
      );
      if (broadcastStatusRows[0]?.status !== "SENDING") break;

      // Reconfere o status bem antes de mandar a mensagem: o destinatário pode ter
      // sido removido da fila (ou marcado pra reenvio de novo) depois que esse lote
      // foi carregado do banco, no início do processamento da campanha.
      const { rows: currentStatusRows } = await pool.query<{ status: string }>(
        "SELECT status FROM whatsapp_broadcast_recipient WHERE id = $1",
        [recipient.id]
      );
      if (currentStatusRows[0]?.status !== "QUEUED") continue;

      try {
        const message = personalizeMessage(broadcast.message, recipient.customer_name);
        await sendCampaignMessage(vendedorId, recipient.phone, message, attachment);
        await pool.query(
          "UPDATE whatsapp_broadcast_recipient SET status = 'SENT', sent_at = now(), updated_at = now() WHERE id = $1",
          [recipient.id]
        );
        if (isNewContactToday) {
          customersSentToday.add(recipient.customer_id);
        }
      } catch (err) {
        logger.error(err, `Falha ao enviar para ${recipient.phone}`);
        await pool.query(
          "UPDATE whatsapp_broadcast_recipient SET status = 'FAILED', error_message = $2, updated_at = now() WHERE id = $1",
          [recipient.id, err instanceof Error ? err.message : String(err)]
        );
      }

      // Atraso configurado pela campanha + variacao aleatoria (0-2s) para reduzir
      // o risco de deteccao de spam/banimento do numero.
      const jitterMs = Math.random() * 2000;
      await new Promise((resolve) => setTimeout(resolve, broadcast.delay_seconds * 1000 + jitterMs));
    }

    const { rows: remaining } = await pool.query(
      "SELECT count(*)::int AS count FROM whatsapp_broadcast_recipient WHERE broadcast_id = $1 AND status = 'QUEUED'",
      [broadcast.id]
    );
    const finalStatus = remaining[0].count > 0 ? "QUEUED" : "DONE";
    // Só atualiza se ainda estiver SENDING: se foi pausada durante o lote, o status
    // já é PAUSED no banco e não deve ser sobrescrito de volta pra QUEUED/DONE aqui.
    await pool.query("UPDATE whatsapp_broadcast SET status = $2, updated_at = now() WHERE id = $1 AND status = 'SENDING'", [
      broadcast.id,
      finalStatus,
    ]);
  } catch (err) {
    logger.error(err, `Falha ao processar campanha ${broadcast.id}`);
    await pool.query(
      "UPDATE whatsapp_broadcast SET status = 'FAILED', updated_at = now() WHERE id = $1 AND status = 'SENDING'",
      [broadcast.id]
    );
  }
}

export function startBroadcastWorker(): void {
  setInterval(() => {
    dispatchQueuedBroadcasts().catch((err) => logger.error(err, "Erro no ciclo do worker de campanhas"));
  }, POLL_INTERVAL_MS);
}
