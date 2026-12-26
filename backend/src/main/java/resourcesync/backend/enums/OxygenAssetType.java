package resourcesync.backend.enums;

public enum OxygenAssetType {
    CYLINDER_POOL,
    LMO_TANK,
    PSA_PLANT,
    CONCENTRATOR_BANK,
    PIPELINE_SUPPLY;

    public boolean isStockBearing() {
        return this == CYLINDER_POOL || this == LMO_TANK;
    }

    public boolean isFlowBased() {
        return this == PSA_PLANT || this == CONCENTRATOR_BANK || this == PIPELINE_SUPPLY;
    }
}
