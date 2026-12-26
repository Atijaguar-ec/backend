package com.abelium.inatrace.ext.traceability;

import java.math.BigDecimal;

public class ApiExtStockOrderAdjustResponse {

    private Long stockOrderId;
    private String internalLotNumber;
    private BigDecimal previousQuantity;
    private BigDecimal deltaQuantity;
    private BigDecimal newQuantity;

    public ApiExtStockOrderAdjustResponse() {
    }

    public ApiExtStockOrderAdjustResponse(Long stockOrderId,
                                          String internalLotNumber,
                                          BigDecimal previousQuantity,
                                          BigDecimal deltaQuantity,
                                          BigDecimal newQuantity) {
        this.stockOrderId = stockOrderId;
        this.internalLotNumber = internalLotNumber;
        this.previousQuantity = previousQuantity;
        this.deltaQuantity = deltaQuantity;
        this.newQuantity = newQuantity;
    }

    public Long getStockOrderId() {
        return stockOrderId;
    }

    public void setStockOrderId(Long stockOrderId) {
        this.stockOrderId = stockOrderId;
    }

    public String getInternalLotNumber() {
        return internalLotNumber;
    }

    public void setInternalLotNumber(String internalLotNumber) {
        this.internalLotNumber = internalLotNumber;
    }

    public BigDecimal getPreviousQuantity() {
        return previousQuantity;
    }

    public void setPreviousQuantity(BigDecimal previousQuantity) {
        this.previousQuantity = previousQuantity;
    }

    public BigDecimal getDeltaQuantity() {
        return deltaQuantity;
    }

    public void setDeltaQuantity(BigDecimal deltaQuantity) {
        this.deltaQuantity = deltaQuantity;
    }

    public BigDecimal getNewQuantity() {
        return newQuantity;
    }

    public void setNewQuantity(BigDecimal newQuantity) {
        this.newQuantity = newQuantity;
    }
}
