package com.abelium.ext.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "ext_user_customer")
public class ExtUserCustomer {

    @Id
    @Column(name = "user_customer_id", nullable = false)
    private Long userCustomerId;

    @Column(name = "person_type", length = 32)
    private String personType;

    @Column(name = "farmer_status", length = 32)
    private String farmerStatus;

    @Column(name = "max_production_quantity", precision = 14, scale = 2)
    private BigDecimal maxProductionQuantity;

    @Column(name = "is_publicly_visible")
    private Boolean publiclyVisible;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Long getUserCustomerId() {
        return userCustomerId;
    }

    public void setUserCustomerId(Long userCustomerId) {
        this.userCustomerId = userCustomerId;
    }

    public String getPersonType() {
        return personType;
    }

    public void setPersonType(String personType) {
        this.personType = personType;
    }

    public String getFarmerStatus() {
        return farmerStatus;
    }

    public void setFarmerStatus(String farmerStatus) {
        this.farmerStatus = farmerStatus;
    }

    public BigDecimal getMaxProductionQuantity() {
        return maxProductionQuantity;
    }

    public void setMaxProductionQuantity(BigDecimal maxProductionQuantity) {
        this.maxProductionQuantity = maxProductionQuantity;
    }

    public Boolean getPubliclyVisible() {
        return publiclyVisible;
    }

    public void setPubliclyVisible(Boolean publiclyVisible) {
        this.publiclyVisible = publiclyVisible;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
