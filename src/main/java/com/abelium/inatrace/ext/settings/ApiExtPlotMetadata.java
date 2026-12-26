package com.abelium.inatrace.ext.settings;

import java.math.BigDecimal;

public class ApiExtPlotMetadata {

    private Long plotId;
    private BigDecimal productionEstimate;
    private String estimateUnit;
    private String dpaCode;

    public Long getPlotId() {
        return plotId;
    }

    public void setPlotId(Long plotId) {
        this.plotId = plotId;
    }

    public BigDecimal getProductionEstimate() {
        return productionEstimate;
    }

    public void setProductionEstimate(BigDecimal productionEstimate) {
        this.productionEstimate = productionEstimate;
    }

    public String getEstimateUnit() {
        return estimateUnit;
    }

    public void setEstimateUnit(String estimateUnit) {
        this.estimateUnit = estimateUnit;
    }

    public String getDpaCode() {
        return dpaCode;
    }

    public void setDpaCode(String dpaCode) {
        this.dpaCode = dpaCode;
    }
}
