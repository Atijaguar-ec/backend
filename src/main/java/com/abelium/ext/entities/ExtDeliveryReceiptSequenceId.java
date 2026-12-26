package com.abelium.ext.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class ExtDeliveryReceiptSequenceId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "receipt_year", nullable = false)
    private Integer receiptYear;

    public ExtDeliveryReceiptSequenceId() {
    }

    public ExtDeliveryReceiptSequenceId(Long companyId, Integer receiptYear) {
        this.companyId = companyId;
        this.receiptYear = receiptYear;
    }

    public Long getCompanyId() {
        return companyId;
    }

    public void setCompanyId(Long companyId) {
        this.companyId = companyId;
    }

    public Integer getReceiptYear() {
        return receiptYear;
    }

    public void setReceiptYear(Integer receiptYear) {
        this.receiptYear = receiptYear;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ExtDeliveryReceiptSequenceId that)) return false;
        return Objects.equals(companyId, that.companyId) && Objects.equals(receiptYear, that.receiptYear);
    }

    @Override
    public int hashCode() {
        return Objects.hash(companyId, receiptYear);
    }
}
