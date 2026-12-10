package com.edmara.alimentos.raffle.dto;

import com.edmara.alimentos.raffle.RaffleCouponCalculator;
import java.math.BigDecimal;

public record RaffleParticipantResponse(
    String phoneLastDigits,
    String customerName,
    BigDecimal totalAmount,
    int firstCoupon,
    int lastCoupon,
    int couponCount
) {

    public static RaffleParticipantResponse from(RaffleCouponCalculator.Participant participant) {
        return new RaffleParticipantResponse(
            RaffleCouponCalculator.lastFourDigits(participant.phone()),
            participant.customerName(),
            participant.totalAmount(),
            participant.firstCoupon(),
            participant.lastCoupon(),
            participant.couponCount()
        );
    }
}
