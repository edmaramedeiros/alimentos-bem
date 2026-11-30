package com.edmara.alimentos.whatsapp;

import java.time.Instant;
import java.util.UUID;

/**
 * Visão resumida de uma campanha para a listagem: traz as contagens de
 * destinatários já agregadas no banco e não carrega o anexo (bytea), que pode
 * ter vários MB por campanha.
 */
public record BroadcastSummary(
    UUID id,
    String message,
    boolean hasAttachment,
    String attachmentFileName,
    String cityFilter,
    String nameFilter,
    int delaySeconds,
    BroadcastStatus status,
    long recipientCount,
    long sentCount,
    long failedCount,
    String createdByName,
    Instant createdAt
) {
}
