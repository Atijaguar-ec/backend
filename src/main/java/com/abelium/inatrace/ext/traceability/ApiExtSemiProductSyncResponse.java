package com.abelium.inatrace.ext.traceability;

public class ApiExtSemiProductSyncResponse {

    private Long semiProductId;
    private String name;
    private boolean created;
    private boolean linkedToAction;

    public ApiExtSemiProductSyncResponse() {
    }

    public ApiExtSemiProductSyncResponse(Long semiProductId, String name, boolean created, boolean linkedToAction) {
        this.semiProductId = semiProductId;
        this.name = name;
        this.created = created;
        this.linkedToAction = linkedToAction;
    }

    public Long getSemiProductId() {
        return semiProductId;
    }

    public void setSemiProductId(Long semiProductId) {
        this.semiProductId = semiProductId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isCreated() {
        return created;
    }

    public void setCreated(boolean created) {
        this.created = created;
    }

    public boolean isLinkedToAction() {
        return linkedToAction;
    }

    public void setLinkedToAction(boolean linkedToAction) {
        this.linkedToAction = linkedToAction;
    }
}
