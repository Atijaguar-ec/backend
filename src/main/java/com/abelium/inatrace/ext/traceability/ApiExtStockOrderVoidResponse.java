package com.abelium.inatrace.ext.traceability;

import java.util.List;

public class ApiExtStockOrderVoidResponse {

    private String lotBase;
    private int voidedCount;
    private List<Long> voidedStockOrderIds;

    public ApiExtStockOrderVoidResponse() {
    }

    public ApiExtStockOrderVoidResponse(String lotBase, int voidedCount, List<Long> voidedStockOrderIds) {
        this.lotBase = lotBase;
        this.voidedCount = voidedCount;
        this.voidedStockOrderIds = voidedStockOrderIds;
    }

    public String getLotBase() {
        return lotBase;
    }

    public void setLotBase(String lotBase) {
        this.lotBase = lotBase;
    }

    public int getVoidedCount() {
        return voidedCount;
    }

    public void setVoidedCount(int voidedCount) {
        this.voidedCount = voidedCount;
    }

    public List<Long> getVoidedStockOrderIds() {
        return voidedStockOrderIds;
    }

    public void setVoidedStockOrderIds(List<Long> voidedStockOrderIds) {
        this.voidedStockOrderIds = voidedStockOrderIds;
    }
}
