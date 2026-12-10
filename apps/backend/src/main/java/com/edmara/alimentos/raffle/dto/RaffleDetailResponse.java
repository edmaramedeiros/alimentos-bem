package com.edmara.alimentos.raffle.dto;

import java.util.List;

/**
 * Detalhe do sorteio. Enquanto couponsFrozen = false, os participantes são uma prévia calculada
 * na hora a partir das vendas; depois do primeiro sorteio, vêm da lista congelada.
 */
public record RaffleDetailResponse(
    RaffleSummaryResponse raffle,
    int totalCoupons,
    List<RaffleParticipantResponse> participants,
    List<RaffleDrawResponse> draws
) {
}
