package com.edmara.alimentos.raffle.dto;

import com.edmara.alimentos.raffle.Raffle;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record RaffleSummaryResponse(
    UUID id,
    String name,
    LocalDate startDate,
    LocalDate endDate,
    BigDecimal couponValue,
    boolean couponsFrozen
) {

    public static RaffleSummaryResponse from(Raffle raffle) {
        return new RaffleSummaryResponse(
            raffle.getId(),
            raffle.getName(),
            raffle.getStartDate(),
            raffle.getEndDate(),
            raffle.getCouponValue(),
            raffle.getCouponsGeneratedAt() != null
        );
    }
}
