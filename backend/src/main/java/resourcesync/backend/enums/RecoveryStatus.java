package resourcesync.backend.enums;

public enum RecoveryStatus {
    ALREADY_ABOVE_TARGET,
    RECOVERED,
    UNACHIEVABLE,
    NOT_RECOVERED_WITHIN_HORIZON,
    INSUFFICIENT_DATA,
    QUARANTINED
}
