package com.abelium.ext.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.Length;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "ext_stock_order")
public class ExtStockOrder {

    @Id
    @Column(name = "stock_order_id", nullable = false)
    private Long stockOrderId;

    @Column(name = "plot_id")
    private Long plotId;

    @Column(name = "parcel_lot", length = 255)
    private String parcelLot;

    @Column(name = "moisture_percentage", precision = 5, scale = 2)
    private BigDecimal moisturePercentage;

    @Column(name = "moisture_weight_deduction", precision = 14, scale = 2)
    private BigDecimal moistureWeightDeduction;

    @Column(name = "variety_code", length = 64)
    private String varietyCode;

    @Column(name = "organic_certification", length = 255)
    private String organicCertification;

    @Column(name = "receipt_number", length = 64)
    private String receiptNumber;

    @Column(name = "quota_year")
    private Integer quotaYear;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Column(name = "cancellation_reason", length = Length.LONG32)
    private String cancellationReason;

    @Column(name = "canceled_by_user_id")
    private Long canceledByUserId;

    public Long getStockOrderId() {
        return stockOrderId;
    }

    public void setStockOrderId(Long stockOrderId) {
        this.stockOrderId = stockOrderId;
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

    public Long getCanceledByUserId() {
        return canceledByUserId;
    }

    public void setCanceledByUserId(Long canceledByUserId) {
        this.canceledByUserId = canceledByUserId;
    }

    public BigDecimal getMoistureWeightDeduction() {
        return moistureWeightDeduction;
    }

    public void setMoistureWeightDeduction(BigDecimal moistureWeightDeduction) {
        this.moistureWeightDeduction = moistureWeightDeduction;
    }

    public String getOrganicCertification() {
        return organicCertification;
    }

    public void setOrganicCertification(String organicCertification) {
        this.organicCertification = organicCertification;
    }
}
