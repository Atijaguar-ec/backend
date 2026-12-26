package com.abelium.ext.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "ext_plot")
public class ExtPlot {

    @Id
    @Column(name = "plot_id", nullable = false)
    private Long plotId;

    @Column(name = "production_estimate", precision = 14, scale = 2)
    private BigDecimal productionEstimate;

    @Column(name = "estimate_unit", length = 32)
    private String estimateUnit;

    @Column(name = "dpa_code", length = 16)
    private String dpaCode;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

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

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
