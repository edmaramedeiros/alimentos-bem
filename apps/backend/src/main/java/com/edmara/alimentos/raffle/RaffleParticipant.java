package com.edmara.alimentos.raffle;

import com.edmara.alimentos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;

@Entity
@Table(name = "raffle_participant")
public class RaffleParticipant extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "raffle_id", nullable = false)
    private Raffle raffle;

    @Column(nullable = false, length = 20)
    private String phone;

    @Column(name = "customer_name", nullable = false, length = 150)
    private String customerName;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "first_coupon", nullable = false)
    private int firstCoupon;

    @Column(name = "last_coupon", nullable = false)
    private int lastCoupon;

    protected RaffleParticipant() {
        // JPA
    }

    public RaffleParticipant(
        Raffle raffle,
        String phone,
        String customerName,
        BigDecimal totalAmount,
        int firstCoupon,
        int lastCoupon
    ) {
        this.raffle = raffle;
        this.phone = phone;
        this.customerName = customerName;
        this.totalAmount = totalAmount;
        this.firstCoupon = firstCoupon;
        this.lastCoupon = lastCoupon;
    }

    public String getPhone() {
        return phone;
    }

    public String getCustomerName() {
        return customerName;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public int getFirstCoupon() {
        return firstCoupon;
    }

    public int getLastCoupon() {
        return lastCoupon;
    }
}
