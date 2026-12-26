import csv
import math
from pathlib import Path

ROOT = Path(r"D:\ResourceSync")
RAW = ROOT / "datasets" / "raw" / "medicines"
OUT = ROOT / "datasets" / "processed" / "medicines"

CONTINUITY = OUT / "SCMD_trust_product_unit_continuity.csv"
PANEL = OUT / "SCMD_research_candidates_strict_observations.csv"
MANIFEST = OUT / "SCMD_research_candidates_strict_series.csv"
SUMMARY = OUT / "SCMD_research_candidates_strict_extraction_summary.txt"

EXPECTED_CANDIDATES = 100_514

SOURCE_HEADERS = [
    "YEAR_MONTH",
    "ODS_CODE",
    "VMP_SNOMED_CODE",
    "VMP_PRODUCT_NAME",
    "UNIT_OF_MEASURE_IDENTIFIER",
    "UNIT_OF_MEASURE_NAME",
    "TOTAL_QUANITY_IN_VMP_UNIT",
    "INDICATIVE_COST",
]


def month_index(value):
    value = str(value).strip()

    if len(value) != 6 or not value.isdigit():
        raise ValueError(f"Invalid YYYYMM month: {value!r}")

    year = int(value[:4])
    month = int(value[4:6])

    if month < 1 or month > 12:
        raise ValueError(f"Invalid month number: {value!r}")

    return year * 12 + month - 1


def month_span(first, last):
    return month_index(last) - month_index(first) + 1


def build_month_mask(first, last):
    start = month_index(first)
    end = month_index(last)

    mask = 0
    for index in range(start, end + 1):
        mask |= 1 << (index - start)

    return mask


def source_files():
    result = []

    for year in range(2019, 2027):
        for month in range(1, 13):
            if (year, month) < (2019, 4):
                continue
            if (year, month) > (2026, 3):
                continue

            result.append(
                RAW / f"SCMD_FINAL_{year}{month:02d}.csv"
            )

    return result


def main():
    OUT.mkdir(parents=True, exist_ok=True)

    if not CONTINUITY.exists():
        raise FileNotFoundError(CONTINUITY)

    print("Loading strict candidate manifest...", flush=True)

    candidates = {}
    manifest_rows = []

    with CONTINUITY.open(
        "r", encoding="utf-8-sig", newline=""
    ) as handle:

        reader = csv.DictReader(handle)

        required = {
            "trust",
            "product_code",
            "product_name_first_seen",
            "product_name_variants",
            "unit_identifier",
            "unit_name",
            "observed_months",
            "first_month",
            "last_month",
            "span_months",
            "missing_months_within_span",
            "rows",
            "negative_rows",
        }

        if not required.issubset(set(reader.fieldnames or [])):
            raise RuntimeError(
                f"Continuity file missing columns: "
                f"{sorted(required - set(reader.fieldnames or []))}"
            )

        for row in reader:
            observed = int(row["observed_months"])
            gaps = int(row["missing_months_within_span"])
            negatives = int(row["negative_rows"])
            name_variants = int(row["product_name_variants"])
            source_rows = int(row["rows"])

            if not (
                observed >= 60
                and gaps == 0
                and negatives == 0
                and name_variants == 1
            ):
                continue

            key = (
                row["trust"].strip(),
                row["product_code"].strip(),
                row["unit_identifier"].strip(),
            )

            if key in candidates:
                raise RuntimeError(
                    f"Duplicate candidate key in continuity file: {key}"
                )

            first = row["first_month"].strip()
            last = row["last_month"].strip()
            span = month_span(first, last)
            recorded_span = int(row["span_months"])

            if not (
                span == observed
                and recorded_span == observed
                and source_rows == observed
            ):
                raise RuntimeError(
                    f"Continuity inconsistency for {key}: "
                    f"observed={observed}, span={span}, "
                    f"recorded_span={recorded_span}, "
                    f"rows={source_rows}"
                )

            candidates[key] = {
                "expected_count": source_rows,
                "expected_mask": build_month_mask(first, last),
                "seen_count": 0,
                "seen_mask": 0,
                "negative_count": 0,
                "name": row["product_name_first_seen"].strip(),
                "first_month": first,
                "last_month": last,
                "unit_name": row["unit_name"].strip(),
            }

            manifest_rows.append({
                "trust": key[0],
                "product_code": key[1],
                "product_name": row["product_name_first_seen"].strip(),
                "unit_identifier": key[2],
                "unit_name": row["unit_name"].strip(),
                "observed_months_expected": observed,
                "expected_observations": source_rows,
                "first_month": first,
                "last_month": last,
                "internal_missing_months": gaps,
                "negative_rows_in_source_audit": negatives,
                "product_name_variants": name_variants,
            })

    candidate_count = len(candidates)

    if candidate_count != EXPECTED_CANDIDATES:
        raise RuntimeError(
            f"Expected {EXPECTED_CANDIDATES:,} candidates; "
            f"found {candidate_count:,}."
        )

    expected_rows = sum(
        item["expected_count"] for item in candidates.values()
    )

    print(f"Strict candidates: {candidate_count:,}")
    print(f"Expected observations: {expected_rows:,}")

    manifest_fields = [
        "trust",
        "product_code",
        "product_name",
        "unit_identifier",
        "unit_name",
        "observed_months_expected",
        "expected_observations",
        "first_month",
        "last_month",
        "internal_missing_months",
        "negative_rows_in_source_audit",
        "product_name_variants",
    ]

    with MANIFEST.open(
        "w", encoding="utf-8-sig", newline=""
    ) as handle:
        writer = csv.DictWriter(handle, fieldnames=manifest_fields)
        writer.writeheader()
        writer.writerows(manifest_rows)

    files = source_files()
    missing_files = []
    unexpected_headers = []

    files_read = 0
    source_rows_scanned = 0
    extracted_rows = 0

    duplicate_candidate_months = 0
    invalid_quantities = 0
    name_mismatches = 0
    unexpected_candidate_months = 0

    temporary_panel = PANEL.with_suffix(".csv.part")

    print("\nStarting source extraction...", flush=True)

    with temporary_panel.open(
        "w", encoding="utf-8-sig", newline=""
    ) as output:

        writer = csv.DictWriter(
            output,
            fieldnames=SOURCE_HEADERS,
            extrasaction="ignore",
        )
        writer.writeheader()

        for path in files:
            if not path.exists():
                missing_files.append(path.name)
                print(f"MISSING: {path.name}", flush=True)
                continue

            expected_month = path.stem.replace("SCMD_FINAL_", "")

            print(f"Processing {path.name}", flush=True)
            files_read += 1

            with path.open(
                "r", encoding="utf-8-sig", newline=""
            ) as source:

                reader = csv.DictReader(source)

                if reader.fieldnames != SOURCE_HEADERS:
                    unexpected_headers.append(path.name)
                    print("  UNEXPECTED HEADER - skipped", flush=True)
                    continue

                for row in reader:
                    source_rows_scanned += 1

                    month = (row.get("YEAR_MONTH") or "").strip()

                    if month != expected_month:
                        continue

                    trust = (row.get("ODS_CODE") or "").strip()
                    product = (
                        row.get("VMP_SNOMED_CODE") or ""
                    ).strip()
                    unit_id = (
                        row.get("UNIT_OF_MEASURE_IDENTIFIER") or ""
                    ).strip()

                    key = (trust, product, unit_id)
                    item = candidates.get(key)

                    if item is None:
                        continue

                    if not (
                        item["first_month"] <= month
                        <= item["last_month"]
                    ):
                        unexpected_candidate_months += 1
                        continue

                    try:
                        quantity = float(
                            row["TOTAL_QUANITY_IN_VMP_UNIT"]
                        )

                        if not math.isfinite(quantity):
                            raise ValueError("Non-finite quantity")

                    except (ValueError, TypeError, KeyError):
                        invalid_quantities += 1
                        continue

                    if quantity < 0:
                        item["negative_count"] += 1

                    product_name = (
                        row.get("VMP_PRODUCT_NAME") or ""
                    ).strip()

                    if product_name != item["name"]:
                        name_mismatches += 1

                    bit = 1 << (
                        month_index(month)
                        - month_index(item["first_month"])
                    )

                    if item["seen_mask"] & bit:
                        duplicate_candidate_months += 1
                    else:
                        item["seen_mask"] |= bit

                    item["seen_count"] += 1
                    extracted_rows += 1

                    writer.writerow({
                        field: row.get(field, "")
                        for field in SOURCE_HEADERS
                    })

            print(
                f"  Scanned: {source_rows_scanned:,} | "
                f"Extracted: {extracted_rows:,}",
                flush=True,
            )

    print("\nChecking extracted observations...", flush=True)

    count_mismatches = 0
    mask_mismatches = 0

    for key, item in candidates.items():
        if item["seen_count"] != item["expected_count"]:
            count_mismatches += 1

        if item["seen_mask"] != item["expected_mask"]:
            mask_mismatches += 1

    negative_candidates = sum(
        item["negative_count"] for item in candidates.values()
    )

    checks = {
        "84 source files read": files_read == 84,
        "No missing source files": not missing_files,
        "No unexpected headers": not unexpected_headers,
        "Extracted count equals expected count":
            extracted_rows == expected_rows,
        "All series observation counts match":
            count_mismatches == 0,
        "All series month masks match":
            mask_mismatches == 0,
        "No duplicate candidate-month records":
            duplicate_candidate_months == 0,
        "No invalid quantities": invalid_quantities == 0,
        "No product-name mismatches": name_mismatches == 0,
        "No unexpected candidate months":
            unexpected_candidate_months == 0,
        "No negative quantities in selected cohort":
            negative_candidates == 0,
    }

    summary_lines = [
        "SCMD STRICT RESEARCH COHORT EXTRACTION",
        "=" * 60,
        f"Source files read: {files_read}",
        f"Source rows scanned: {source_rows_scanned:,}",
        f"Strict candidate series: {candidate_count:,}",
        f"Expected observations: {expected_rows:,}",
        f"Extracted observations: {extracted_rows:,}",
        f"Series count mismatches: {count_mismatches}",
        f"Series month-mask mismatches: {mask_mismatches}",
        f"Duplicate candidate-month records: {duplicate_candidate_months}",
        f"Invalid quantities: {invalid_quantities}",
        f"Product-name mismatches: {name_mismatches}",
        f"Unexpected candidate months: {unexpected_candidate_months}",
        f"Negative candidate quantities: {negative_candidates}",
        f"Missing files: {len(missing_files)}",
        f"Unexpected headers: {len(unexpected_headers)}",
        "",
        "VALIDATION CHECKS",
    ]

    for name, passed in checks.items():
        summary_lines.append(
            f"{'PASS' if passed else 'FAIL'}: {name}"
        )

    all_passed = all(checks.values())

    if all_passed:
        temporary_panel.replace(PANEL)
        summary_lines.extend([
            "",
            "RESULT: ALL CHECKS PASSED",
            f"Panel: {PANEL}",
            f"Manifest: {MANIFEST}",
        ])
    else:
        summary_lines.extend([
            "",
            "RESULT: VALIDATION FAILED",
            f"Temporary panel retained: {temporary_panel}",
            "Do not use this panel for modelling.",
        ])

    SUMMARY.write_text(
        "\n".join(summary_lines) + "\n",
        encoding="utf-8",
    )

    print("\n" + "\n".join(summary_lines), flush=True)


if __name__ == "__main__":
    main()
