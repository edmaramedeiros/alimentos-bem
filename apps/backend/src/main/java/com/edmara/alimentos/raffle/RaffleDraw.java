package com.edmara.alimentos.raffle;

import com.edmara.alimentos.common.BaseEntity;
import com.edmara.alimentos.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "raffle_draw")
public class RaffleDraw extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "raffle_id", nullable = false)
    private Raffle raffle;

    @Column(name = "coupon_number", nullable = false)
    private int couponNumber;

    @Column(nullable = false, length = 20)
    private String phone;

    @Column(name = "customer_name", nullable = false, length = 150)
    private String customerName;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "drawn_by", nullable = false)
    private AppUser drawnBy;

    protected RaffleDraw() {
        // JPA
    }

    public RaffleDraw(Raffle raffle, int couponNumber, String phone, String customerName, AppUser drawnBy) {
        this.raffle = raffle;
        this.couponNumber = couponNumber;
        this.phone = phone;
        this.customerName = customerName;
        this.drawnBy = drawnBy;
    }

    public int getCouponNumber() {
        return couponNumber;
    }

    public String getPhone() {
        return phone;
    }

    public String getCustomerName() {
        return customerName;
    }
}
