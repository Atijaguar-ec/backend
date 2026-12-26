package com.abelium.ext.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "ext_processing_sync_ledger")
public class ExtProcessingSyncLedger {

    @Id
    @Column(name = "idempotency_key", length = 128, nullable = false)
    private String idempotencyKey;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "processing_order_id", nullable = false)
    private Long processingOrderId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public Long getCompanyId() {
        return companyId;
    }

    public void setCompanyId(Long companyId) {
        this.companyId = companyId;
    }

    public Long getProcessingOrderId() {
        return processingOrderId;
    }

    public void setProcessingOrderId(Long processingOrderId) {
        this.processingOrderId = processingOrderId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
