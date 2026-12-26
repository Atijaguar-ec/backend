package com.abelium.inatrace.ext.traceability;

public class ApiExtProcessingSyncResponse {

    private String idempotencyKey;
    private Long processingOrderId;
    private boolean duplicate;

    public ApiExtProcessingSyncResponse() {
    }

    public ApiExtProcessingSyncResponse(String idempotencyKey, Long processingOrderId, boolean duplicate) {
        this.idempotencyKey = idempotencyKey;
        this.processingOrderId = processingOrderId;
        this.duplicate = duplicate;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public Long getProcessingOrderId() {
        return processingOrderId;
    }

    public void setProcessingOrderId(Long processingOrderId) {
        this.processingOrderId = processingOrderId;
    }

    public boolean isDuplicate() {
        return duplicate;
    }

    public void setDuplicate(boolean duplicate) {
        this.duplicate = duplicate;
    }
}
