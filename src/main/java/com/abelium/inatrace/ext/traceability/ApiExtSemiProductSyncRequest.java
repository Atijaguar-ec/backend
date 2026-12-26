package com.abelium.inatrace.ext.traceability;

import jakarta.validation.constraints.NotBlank;

/**
 * Domain-neutral request to idempotently synchronize a dynamic catalog semi-product
 * (e.g. a graded size/caliber) into core value chains and a target processing action.
 */
public class ApiExtSemiProductSyncRequest {

    private Long companyId;

    @NotBlank
    private String name;

    private String description;

    private String unitCode;

    private String actionPrefix;

    private String inputSemiProductHint;

    public Long getCompanyId() {
        return companyId;
    }

    public void setCompanyId(Long companyId) {
        this.companyId = companyId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getUnitCode() {
        return unitCode;
    }

    public void setUnitCode(String unitCode) {
        this.unitCode = unitCode;
    }

    public String getActionPrefix() {
        return actionPrefix;
    }

    public void setActionPrefix(String actionPrefix) {
        this.actionPrefix = actionPrefix;
    }

    public String getInputSemiProductHint() {
        return inputSemiProductHint;
    }

    public void setInputSemiProductHint(String inputSemiProductHint) {
        this.inputSemiProductHint = inputSemiProductHint;
    }
}
