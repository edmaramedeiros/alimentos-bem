package com.edmara.alimentos.raffle;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Regra dos cupons do sorteio: soma as compras por telefone (normalizado) e dá um cupom a cada
 * "valor do cupom" atingido (arredondando para baixo). Os números são sequenciais a partir de 1,
 * na ordem da primeira compra de cada telefone no período.
 */
public final class RaffleCouponCalculator {

    /** Uma venda já filtrada (período e status) com o telefone do cliente como está no cadastro. */
    public record SaleInput(String rawPhone, String customerName, Instant saleDate, BigDecimal amount) {
    }

    /** Participante com sua faixa de cupons [firstCoupon, lastCoupon]. */
    public record Participant(String phone, String customerName, BigDecimal totalAmount, int firstCoupon, int lastCoupon) {

        public int couponCount() {
            return lastCoupon - firstCoupon + 1;
        }
    }

    private RaffleCouponCalculator() {
    }

    public static List<Participant> calculate(List<SaleInput> sales, BigDecimal couponValue) {
        Map<String, Accumulator> byPhone = new LinkedHashMap<>();
        for (SaleInput sale : sales) {
            String phone = normalizePhone(sale.rawPhone());
            if (phone == null || sale.amount() == null) {
                continue;
            }
            Accumulator acc = byPhone.computeIfAbsent(phone, Accumulator::new);
            acc.add(sale);
        }

        List<Accumulator> ordered = new ArrayList<>(byPhone.values());
        ordered.sort(Comparator.comparing((Accumulator a) -> a.firstSaleDate).thenComparing(a -> a.phone));

        List<Participant> participants = new ArrayList<>();
        int nextCoupon = 1;
        for (Accumulator acc : ordered) {
            int coupons = acc.total.divide(couponValue, 0, RoundingMode.FLOOR).intValueExact();
            if (coupons <= 0) {
                continue;
            }
            participants.add(new Participant(acc.phone, acc.latestName, acc.total, nextCoupon, nextCoupon + coupons - 1));
            nextCoupon += coupons;
        }
        return participants;
    }

    /**
     * Deixa só os dígitos e remove o DDI 55, para que "(65) 99999-1234" e "+55 65 99999-1234"
     * contem como o mesmo cliente. Telefones com menos de 8 dígitos são descartados.
     */
    public static String normalizePhone(String rawPhone) {
        if (rawPhone == null) {
            return null;
        }
        String digits = rawPhone.replaceAll("\\D", "");
        if (digits.startsWith("55") && digits.length() >= 12) {
            digits = digits.substring(2);
        }
        return digits.length() >= 8 ? digits : null;
    }

    public static String lastFourDigits(String phone) {
        return phone.substring(phone.length() - 4);
    }

    private static final class Accumulator {
        private final String phone;
        private BigDecimal total = BigDecimal.ZERO;
        private Instant firstSaleDate;
        private Instant latestSaleDate;
        private String latestName;

        private Accumulator(String phone) {
            this.phone = phone;
        }

        private void add(SaleInput sale) {
            total = total.add(sale.amount());
            if (firstSaleDate == null || sale.saleDate().isBefore(firstSaleDate)) {
                firstSaleDate = sale.saleDate();
            }
            // Telefone compartilhado por mais de um cadastro: usa o nome da compra mais recente.
            if (latestSaleDate == null || !sale.saleDate().isBefore(latestSaleDate)) {
                latestSaleDate = sale.saleDate();
                latestName = sale.customerName();
            }
        }
    }
}
