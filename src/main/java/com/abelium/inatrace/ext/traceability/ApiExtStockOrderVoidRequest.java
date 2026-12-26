package com.abelium.inatrace.ext.traceability;

import jakarta.validation.constraints.NotBlank;

/**
 * Domain-neutral request to void all processing {@code StockOrder} sub-lots derived from a base lot
 * (exact {@code lotBase} and prefixed {@code lotBase-*}) and mark them canceled in {@code ext_stock_order}.
 */
public class ApiExtStockOrderVoidRequest {

    private Long companyId;

    @NotBlank
    private String lotBase;

    @NotBlank
    private String reason;

    private String auditNote;

    public Long getCompanyId() {
        return companyId;
    }

    public void setCompanyId(Long companyId) {
        this.companyId = companyId;
    }

    public String getLotBase() {
        return lotBase;
    }

    public void setLotBase(String lotBase) {
        this.lotBase = lotBase;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getAuditNote() {
        return auditNote;
    }

    public void setAuditNote(String auditNote) {
        this.auditNote = auditNote;
    }
}
