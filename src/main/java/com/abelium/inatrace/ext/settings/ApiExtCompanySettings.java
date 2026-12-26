package com.abelium.inatrace.ext.settings;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public class ApiExtCompanySettings {

    private Boolean enableDeliveryReceipt = false;
    private Boolean enablePublicDeliveryReceipt = false;
    private Boolean enableQuotaBalance = false;
    private Integer quotaAlertThresholdPercent = 80;
    private BigDecimal estimateToOrderUnitFactor = new BigDecimal("100");
    private String qualityDeductionStrategy = "WET_BEAN";
    private Boolean parcelLotFreeText = true;
    private Boolean lockDeliveryDateToToday = false;
    private String receiptPrefix = "REC";
    private Boolean customBiDashboards = false;
    private List<String> enabledReportSlugs = List.of();
    private Map<String, Object> additionalProperties = Map.of();

    public Boolean getEnableDeliveryReceipt() {
        return enableDeliveryReceipt;
    }

    public void setEnableDeliveryReceipt(Boolean enableDeliveryReceipt) {
        this.enableDeliveryReceipt = enableDeliveryReceipt;
    }

    public Boolean getEnablePublicDeliveryReceipt() {
        return enablePublicDeliveryReceipt;
    }

    public void setEnablePublicDeliveryReceipt(Boolean enablePublicDeliveryReceipt) {
        this.enablePublicDeliveryReceipt = enablePublicDeliveryReceipt;
    }

    public Boolean getEnableQuotaBalance() {
        return enableQuotaBalance;
    }

    public void setEnableQuotaBalance(Boolean enableQuotaBalance) {
        this.enableQuotaBalance = enableQuotaBalance;
    }

    public Integer getQuotaAlertThresholdPercent() {
        return quotaAlertThresholdPercent;
    }

    public void setQuotaAlertThresholdPercent(Integer quotaAlertThresholdPercent) {
        this.quotaAlertThresholdPercent = quotaAlertThresholdPercent;
    }

    public BigDecimal getEstimateToOrderUnitFactor() {
        return estimateToOrderUnitFactor;
    }

    public void setEstimateToOrderUnitFactor(BigDecimal estimateToOrderUnitFactor) {
        this.estimateToOrderUnitFactor = estimateToOrderUnitFactor;
    }

    public String getQualityDeductionStrategy() {
        return qualityDeductionStrategy;
    }

    public void setQualityDeductionStrategy(String qualityDeductionStrategy) {
        this.qualityDeductionStrategy = qualityDeductionStrategy;
    }

    public Boolean getParcelLotFreeText() {
        return parcelLotFreeText;
    }

    public void setParcelLotFreeText(Boolean parcelLotFreeText) {
        this.parcelLotFreeText = parcelLotFreeText;
    }

    public Boolean getLockDeliveryDateToToday() {
        return lockDeliveryDateToToday;
    }

    public void setLockDeliveryDateToToday(Boolean lockDeliveryDateToToday) {
        this.lockDeliveryDateToToday = lockDeliveryDateToToday;
    }

    public String getReceiptPrefix() {
        return receiptPrefix;
    }

    public void setReceiptPrefix(String receiptPrefix) {
        this.receiptPrefix = receiptPrefix;
    }

    public Boolean getCustomBiDashboards() {
        return customBiDashboards;
    }

    public void setCustomBiDashboards(Boolean customBiDashboards) {
        this.customBiDashboards = customBiDashboards;
    }

    public List<String> getEnabledReportSlugs() {
        return enabledReportSlugs;
    }

    public void setEnabledReportSlugs(List<String> enabledReportSlugs) {
        this.enabledReportSlugs = enabledReportSlugs;
    }

    public Map<String, Object> getAdditionalProperties() {
        return additionalProperties;
    }

    public void setAdditionalProperties(Map<String, Object> additionalProperties) {
        this.additionalProperties = additionalProperties;
    }
}
