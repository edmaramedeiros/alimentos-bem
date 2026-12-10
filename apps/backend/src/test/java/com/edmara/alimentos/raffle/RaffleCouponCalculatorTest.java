package com.edmara.alimentos.raffle;

import static org.assertj.core.api.Assertions.assertThat;

import com.edmara.alimentos.raffle.RaffleCouponCalculator.Participant;
import com.edmara.alimentos.raffle.RaffleCouponCalculator.SaleInput;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class RaffleCouponCalculatorTest {

    private static final Instant DAY1 = Instant.parse("2026-12-01T12:00:00Z");
    private static final Instant DAY2 = Instant.parse("2026-12-02T12:00:00Z");
    private static final Instant DAY3 = Instant.parse("2026-12-03T12:00:00Z");

    @Test
    void somaPorTelefoneNormalizadoEArredondaCuponsParaBaixo() {
        List<Participant> result = RaffleCouponCalculator.calculate(
            List.of(
                new SaleInput("(65) 99999-1234", "Ana", DAY2, new BigDecimal("60.00")),
                new SaleInput("+55 65 99999-1234", "Ana Paula", DAY3, new BigDecimal("50.00")),
                new SaleInput("65 98888-5678", "Bia", DAY1, new BigDecimal("149.99"))
            ),
            new BigDecimal("50.00")
        );

        // Bia comprou primeiro: recebe os cupons 1-2 (149,99 / 50 = 2); Ana soma 110 -> cupons 3-4.
        assertThat(result).containsExactly(
            new Participant("65988885678", "Bia", new BigDecimal("149.99"), 1, 2),
            new Participant("65999991234", "Ana Paula", new BigDecimal("110.00"), 3, 4)
        );
    }

    @Test
    void ignoraQuemNaoAtingeUmCupomETelefonesInvalidos() {
        List<Participant> result = RaffleCouponCalculator.calculate(
            List.of(
                new SaleInput("65 97777-0001", "Caio", DAY1, new BigDecimal("49.99")),
                new SaleInput(null, "Sem telefone", DAY1, new BigDecimal("500.00")),
                new SaleInput("123", "Telefone curto", DAY1, new BigDecimal("500.00")),
                new SaleInput("65 96666-0002", "Duda", DAY2, new BigDecimal("50.00"))
            ),
            new BigDecimal("50.00")
        );

        assertThat(result).containsExactly(new Participant("65966660002", "Duda", new BigDecimal("50.00"), 1, 1));
        assertThat(RaffleCouponCalculator.lastFourDigits(result.get(0).phone())).isEqualTo("0002");
    }
}
