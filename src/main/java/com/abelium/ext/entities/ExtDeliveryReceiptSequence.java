package com.abelium.ext.entities;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "ext_delivery_receipt_sequence")
public class ExtDeliveryReceiptSequence {

    @EmbeddedId
    private ExtDeliveryReceiptSequenceId id;

    @Column(name = "last_number", nullable = false)
    private Long lastNumber = 0L;

    public ExtDeliveryReceiptSequence() {
    }

    public ExtDeliveryReceiptSequence(ExtDeliveryReceiptSequenceId id, Long lastNumber) {
        this.id = id;
        this.lastNumber = lastNumber;
    }

    public ExtDeliveryReceiptSequenceId getId() {
        return id;
    }

    public void setId(ExtDeliveryReceiptSequenceId id) {
        this.id = id;
    }

    public Long getLastNumber() {
        return lastNumber;
    }

    public void setLastNumber(Long lastNumber) {
        this.lastNumber = lastNumber;
    }
}
