package com.abelium.inatrace.ext.intake;

import com.abelium.inatrace.components.stockorder.api.ApiStockOrder;

import java.math.BigDecimal;

public class ApiExtStockOrderRequest {

    private ApiStockOrder stockOrder;
    private Long plotId;
    private String parcelLot;
    private BigDecimal moisturePercentage;
    private String varietyCode;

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
}
