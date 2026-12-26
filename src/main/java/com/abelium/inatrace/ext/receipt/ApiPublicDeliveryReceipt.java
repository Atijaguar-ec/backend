package com.abelium.inatrace.ext.receipt;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Privacy-by-Design public receipt DTO (LOPDP / Ley 1581 / GDPR compliant).
 * Exposes zero PII (no national IDs, phone numbers, emails, bank accounts, or commercial prices).
 */
public class ApiPublicDeliveryReceipt {

    private Long stockOrderId;
    private String receiptNumber;
    private String companyName;
    private String facilityName;
    private String lotIdentifier;
    private String productLabel;
    private String measureUnitCode;
    private String parcelLot;
    private String producerInitials;
    private String varietyCode;
    private LocalDate deliveryDate;
    private BigDecimal grossQuantity;
    private BigDecimal tare;
    private BigDecimal moisturePercentage;
    private BigDecimal damagedWeightDeduction;
    private BigDecimal netQuantity;
    private Boolean organic;

    public Long getStockOrderId() {
        return stockOrderId;
    }

    public void setStockOrderId(Long stockOrderId) {
        this.stockOrderId = stockOrderId;
    }

    public String getReceiptNumber() {
        return receiptNumber;
    }

    public void setReceiptNumber(String receiptNumber) {
        this.receiptNumber = receiptNumber;
    }

    public String getCompanyName() {
        return companyName;
    }

    public void setCompanyName(String companyName) {
        this.companyName = companyName;
    }

    public String getFacilityName() {
        return facilityName;
    }

    public void setFacilityName(String facilityName) {
        this.facilityName = facilityName;
    }

    public String getLotIdentifier() {
        return lotIdentifier;
    }

    public void setLotIdentifier(String lotIdentifier) {
        this.lotIdentifier = lotIdentifier;
    }

    public String getProductLabel() {
        return productLabel;
    }

    public void setProductLabel(String productLabel) {
        this.productLabel = productLabel;
    }

    public String getMeasureUnitCode() {
        return measureUnitCode;
    }

    public void setMeasureUnitCode(String measureUnitCode) {
        this.measureUnitCode = measureUnitCode;
    }

    public String getParcelLot() {
        return parcelLot;
    }

    public void setParcelLot(String parcelLot) {
        this.parcelLot = parcelLot;
    }

    public String getProducerInitials() {
        return producerInitials;
    }

    public void setProducerInitials(String producerInitials) {
        this.producerInitials = producerInitials;
    }

    public String getVarietyCode() {
        return varietyCode;
    }

    public void setVarietyCode(String varietyCode) {
        this.varietyCode = varietyCode;
    }

    public LocalDate getDeliveryDate() {
        return deliveryDate;
    }

    public void setDeliveryDate(LocalDate deliveryDate) {
        this.deliveryDate = deliveryDate;
    }

    public BigDecimal getGrossQuantity() {
        return grossQuantity;
    }

    public void setGrossQuantity(BigDecimal grossQuantity) {
        this.grossQuantity = grossQuantity;
    }

    public BigDecimal getTare() {
        return tare;
    }

    public void setTare(BigDecimal tare) {
        this.tare = tare;
    }

    public BigDecimal getMoisturePercentage() {
        return moisturePercentage;
    }

    public void setMoisturePercentage(BigDecimal moisturePercentage) {
        this.moisturePercentage = moisturePercentage;
    }

    public BigDecimal getDamagedWeightDeduction() {
        return damagedWeightDeduction;
    }

    public void setDamagedWeightDeduction(BigDecimal damagedWeightDeduction) {
        this.damagedWeightDeduction = damagedWeightDeduction;
    }

    public BigDecimal getNetQuantity() {
        return netQuantity;
    }

    public void setNetQuantity(BigDecimal netQuantity) {
        this.netQuantity = netQuantity;
    }

    public Boolean getOrganic() {
        return organic;
    }

    public void setOrganic(Boolean organic) {
        this.organic = organic;
    }
}
