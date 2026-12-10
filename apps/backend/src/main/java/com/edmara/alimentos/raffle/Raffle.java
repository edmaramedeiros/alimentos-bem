package com.edmara.alimentos.raffle;

import com.edmara.alimentos.common.BaseEntity;
import com.edmara.alimentos.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "raffle")
public class Raffle extends BaseEntity {

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "coupon_value", nullable = false, precision = 10, scale = 2)
    private BigDecimal couponValue;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private AppUser createdBy;

    @Column(name = "coupons_generated_at")
    private Instant couponsGeneratedAt;

    protected Raffle() {
        // JPA
    }

    public Raffle(String name, LocalDate startDate, LocalDate endDate, BigDecimal couponValue, AppUser createdBy) {
        this.name = name;
        this.startDate = startDate;
        this.endDate = endDate;
        this.couponValue = couponValue;
        this.createdBy = createdBy;
    }

    public String getName() {
        return name;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public BigDecimal getCouponValue() {
        return couponValue;
    }

    public AppUser getCreatedBy() {
        return createdBy;
    }

    public Instant getCouponsGeneratedAt() {
        return couponsGeneratedAt;
    }

    public void setCouponsGeneratedAt(Instant couponsGeneratedAt) {
        this.couponsGeneratedAt = couponsGeneratedAt;
    }
}
