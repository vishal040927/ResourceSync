package resourcesync.backend.service;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;

/**
 * Shared genuine-data provenance, unit, reliability, and numeric validation helpers.
 */
public final class ObservationSourceValidator {

    public static final String GENUINE_HOSPITAL = "GENUINE_HOSPITAL";
    public static final double COUNT_TOLERANCE = 1e-6;
    public static final double VOLUME_TOLERANCE = 1e-4;

    public static final Set<String> VALID_RELIABILITY = Set.of(
            "CONFIRMED", "ESTIMATED", "UNKNOWN"
    );

    public static final Set<String> VALID_AVAILABILITY_STATUS = Set.of(
            "AVAILABLE", "PARTIALLY_AVAILABLE", "UNAVAILABLE", "UNKNOWN"
    );

    public static final Set<String> PERMITTED_OXYGEN_UNITS = Set.of(
            "cylinders", "litres_lmo", "m3_gas", "lpm", "nm3_per_hour"
    );

    public static final Set<String> PERMITTED_OXYGEN_FLOW_UNITS = Set.of(
            "lpm", "nm3_per_hour"
    );

    public static final Set<String> PERMITTED_MEDICINE_UNITS = Set.of(
            "tablets", "capsules", "vials", "ampoules", "bottles",
            "bags", "sachets", "syringes", "units", "ml", "grams"
    );

    public static final Set<String> PERMITTED_RESEARCH_CATEGORIES = Set.of(
            "GENERAL_ACUTE", "ADULT_CRITICAL_CARE", "NEONATAL_ICU", "PAEDIATRIC_ICU"
    );

    private ObservationSourceValidator() {
    }

    public static boolean isInvalidOrSyntheticSource(String dataSource, String remarks) {
        if (dataSource == null || dataSource.isBlank()) {
            return true;
        }
        String src = dataSource.trim().toLowerCase(Locale.ROOT);
        String rem = remarks == null ? "" : remarks.trim().toLowerCase(Locale.ROOT);

        if (src.equals("synthetic_simulation")
                || src.equals("synthetic")
                || src.equals("test")
                || src.equals("test data")
                || src.startsWith("mock_")
                || src.contains("synthetic_experiment")
                || src.contains("demo_scenario")
                || src.contains("illustrative_synthetic_demo")
                || src.contains("not_a_hospital_record")) {
            return true;
        }
        return rem.contains("test entry only")
                || rem.contains("illustrative test")
                || rem.contains("hardening test")
                || rem.contains("illustrative_synthetic_demo")
                || rem.contains("not_a_hospital_record");
    }

    public static boolean isValidGenuineDate(LocalDate date) {
        return date != null && !date.isAfter(LocalDate.now());
    }

    public static boolean isFiniteNonNegative(Double value) {
        return value != null && Double.isFinite(value) && value >= 0.0;
    }

    public static boolean isWholeNumber(Double value) {
        return value != null && Double.isFinite(value)
                && Math.abs(value - Math.rint(value)) <= COUNT_TOLERANCE;
    }

    public static String normalizeUpper(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    public static String normalizeLower(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isValidReliability(String reliability) {
        return VALID_RELIABILITY.contains(normalizeUpper(reliability));
    }

    public static boolean isValidBedAvailabilityStatus(String status) {
        return VALID_AVAILABILITY_STATUS.contains(normalizeUpper(status));
    }
}
