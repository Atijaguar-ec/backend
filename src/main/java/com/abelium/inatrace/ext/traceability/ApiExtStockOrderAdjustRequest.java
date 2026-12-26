package com.abelium.inatrace.ext.traceability;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Domain-neutral request to adjust the quantity of a processing {@code StockOrder}
 * sub-lot through Hibernate/Envers instead of direct SQL writes.
 */
public class ApiExtStockOrderAdjustRequest {

    private Long companyId;

    @NotBlank
    private String internalLotNumber;

    @NotNull
    private BigDecimal deltaQuantity;

    private String auditNote;

    public Long getCompanyId() {
        return companyId;
    }

    public void setCompanyId(Long companyId) {
        this.companyId = companyId;
    }

    public String getInternalLotNumber() {
        return internalLotNumber;
    }

    public void setInternalLotNumber(String internalLotNumber) {
        this.internalLotNumber = internalLotNumber;
    }

    public BigDecimal getDeltaQuantity() {
        return deltaQuantity;
    }

    public void setDeltaQuantity(BigDecimal deltaQuantity) {
        this.deltaQuantity = deltaQuantity;
    }

    public String getAuditNote() {
        return auditNote;
    }

    public void setAuditNote(String auditNote) {
        this.auditNote = auditNote;
    }
}
