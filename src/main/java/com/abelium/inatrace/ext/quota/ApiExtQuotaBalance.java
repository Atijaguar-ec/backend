package com.abelium.inatrace.ext.quota;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

public class ApiExtQuotaBalance {

    private Long plotId;
    private String parcelLot;
    private int year;
    private boolean quotaEnabled;
    private BigDecimal maxAllowedQuantity;
    private BigDecimal deliveredQuantity;
    private BigDecimal requestedQuantity;
    private BigDecimal remainingBalance;
    private BigDecimal projectedUsedPercent;
    private int alertThresholdPercent;
    private boolean nearLimit;
    private boolean exceeded;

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

    public int getYear() {
        return year;
    }

    public void setYear(int year) {
        this.year = year;
    }

    public boolean isQuotaEnabled() {
        return quotaEnabled;
    }

    public void setQuotaEnabled(boolean quotaEnabled) {
        this.quotaEnabled = quotaEnabled;
    }

    public BigDecimal getMaxAllowedQuantity() {
        return maxAllowedQuantity;
    }

    public void setMaxAllowedQuantity(BigDecimal maxAllowedQuantity) {
        this.maxAllowedQuantity = maxAllowedQuantity;
    }

    public BigDecimal getDeliveredQuantity() {
        return deliveredQuantity;
    }

    public void setDeliveredQuantity(BigDecimal deliveredQuantity) {
        this.deliveredQuantity = deliveredQuantity;
    }

    public BigDecimal getRequestedQuantity() {
        return requestedQuantity;
    }

    public void setRequestedQuantity(BigDecimal requestedQuantity) {
        this.requestedQuantity = requestedQuantity;
    }

    public BigDecimal getRemainingBalance() {
        return remainingBalance;
    }

    public void setRemainingBalance(BigDecimal remainingBalance) {
        this.remainingBalance = remainingBalance;
    }

    public BigDecimal getProjectedUsedPercent() {
        return projectedUsedPercent;
    }

    public void setProjectedUsedPercent(BigDecimal projectedUsedPercent) {
        this.projectedUsedPercent = projectedUsedPercent;
    }

    public int getAlertThresholdPercent() {
        return alertThresholdPercent;
    }

    public void setAlertThresholdPercent(int alertThresholdPercent) {
        this.alertThresholdPercent = alertThresholdPercent;
    }

    public boolean isNearLimit() {
        return nearLimit;
    }

    public void setNearLimit(boolean nearLimit) {
        this.nearLimit = nearLimit;
    }

    public boolean isExceeded() {
        return exceeded;
    }

    public void setExceeded(boolean exceeded) {
        this.exceeded = exceeded;
    }

    @JsonProperty("totalDelivered")
    public BigDecimal getTotalDelivered() {
        return deliveredQuantity;
    }

    @JsonProperty("isExceeded")
    public boolean isExceededLegacyFlag() {
        return exceeded;
    }

    @JsonProperty("isNearLimit")
    public boolean isNearLimitLegacyFlag() {
        return nearLimit;
    }
}
