package com.edmara.alimentos.raffle.dto;

import com.edmara.alimentos.raffle.RaffleCouponCalculator;
import com.edmara.alimentos.raffle.RaffleDraw;
import java.time.Instant;
import java.util.UUID;

public record RaffleDrawResponse(UUID id, int couponNumber, String phoneLastDigits, String customerName, Instant drawnAt) {

    public static RaffleDrawResponse from(RaffleDraw draw) {
        return new RaffleDrawResponse(
            draw.getId(),
            draw.getCouponNumber(),
            RaffleCouponCalculator.lastFourDigits(draw.getPhone()),
            draw.getCustomerName(),
            draw.getCreatedAt()
        );
    }
}
