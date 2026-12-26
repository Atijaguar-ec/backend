package com.abelium.inatrace.ext.intake;

import com.abelium.inatrace.components.stockorder.api.ApiStockOrder;
import com.abelium.inatrace.ext.quota.ApiExtQuotaBalance;

import java.math.BigDecimal;
import java.time.Instant;

public class ApiExtStockOrderResponse {

    private Long id;
    private ApiStockOrder stockOrder;
    private Long plotId;
    private String parcelLot;
    private BigDecimal moisturePercentage;
    private String varietyCode;
    private String receiptNumber;
    private Integer quotaYear;
    private boolean canceled;
    private Instant canceledAt;
    private String cancellationReason;
    private ApiExtQuotaBalance quotaStatus;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public ApiStockOrder getStockOrder() {
        return stockOrder;
    }

    public void setStockOrder(ApiStockOrder stockOrder) {
        this.stockOrder = stockOrder;
    }

    public Long getPlotId() {
        return plotId;
    }

    public void setPlotId(Long plotId) {
        this.plotId = plotId;
    }

    public String getParcelLot() {
        return parcelLot;
    }

    public void setParcelLot(String parcelLot) {
        this.parcelLot = parcelLot;
    }

    public BigDecimal getMoisturePercentage() {
        return moisturePercentage;
    }

    public void setMoisturePercentage(BigDecimal moisturePercentage) {
        this.moisturePercentage = moisturePercentage;
    }

    public String getVarietyCode() {
        return varietyCode;
    }

    public void setVarietyCode(String varietyCode) {
        this.varietyCode = varietyCode;
    }

    public String getReceiptNumber() {
        return receiptNumber;
    }

    public void setReceiptNumber(String receiptNumber) {
        this.receiptNumber = receiptNumber;
    }

    public Integer getQuotaYear() {
        return quotaYear;
    }

    public void setQuotaYear(Integer quotaYear) {
        this.quotaYear = quotaYear;
    }

    public boolean isCanceled() {
        return canceled;
    }

    public void setCanceled(boolean canceled) {
        this.canceled = canceled;
    }

    public Instant getCanceledAt() {
        return canceledAt;
    }

    public void setCanceledAt(Instant canceledAt) {
        this.canceledAt = canceledAt;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public ApiExtQuotaBalance getQuotaStatus() {
        return quotaStatus;
    }

    public void setQuotaStatus(ApiExtQuotaBalance quotaStatus) {
        this.quotaStatus = quotaStatus;
    }
}
