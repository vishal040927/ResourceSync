from collections import defaultdict
from datetime import timedelta
from statistics import mean

from app.schemas import (
    TrainingObservation,
    ResourceFeatureRow,
)


class FeatureEngineeringService:

    @staticmethod
    def generate_features(
        observations: list[TrainingObservation],
    ) -> tuple[list[ResourceFeatureRow], int, list[str]]:

        grouped = defaultdict(list)
        warnings = []
        duplicate_count = 0

        for observation in observations:
            grouped[observation.resourceId].append(observation)

        feature_rows = []

        for resource_id, records in grouped.items():

            records.sort(key=lambda item: item.snapshotDate)

            date_counts = defaultdict(int)

            for record in records:
                date_counts[record.snapshotDate] += 1

            duplicate_dates = {
                snapshot_date
                for snapshot_date, count in date_counts.items()
                if count > 1
            }

            duplicate_count += sum(
                count - 1
                for count in date_counts.values()
                if count > 1
            )

            records_by_date = {
                record.snapshotDate: record
                for record in records
            }

            for index, current in enumerate(records):

                previous = (
                    records[index - 1]
                    if index > 0
                    else None
                )

                seven_days_ago = current.snapshotDate - timedelta(days=7)

                seven_day_record = records_by_date.get(
                    seven_days_ago
                )

                previous_records = records[max(0, index - 7):index]

                previous_in_use_values = [
                    item.inUseQuantity
                    for item in previous_records
                    if item.inUseQuantity is not None
                ]

                previous_available_values = [
                    item.availableQuantity
                    for item in previous_records
                    if item.availableQuantity is not None
                ]

                missing_target = (
                    current.availableQuantity is None
                    or current.inUseQuantity is None
                )

                invalid_target = (
                    current.availableQuantity is not None
                    and current.availableQuantity < 0
                ) or (
                    current.inUseQuantity is not None
                    and current.inUseQuantity < 0
                )

                duplicate_resource_date = (
                    current.snapshotDate in duplicate_dates
                )

                training_eligible = (
                    previous is not None
                    and not missing_target
                    and not invalid_target
                    and not duplicate_resource_date
                )

                reasons = []

                if previous is None:
                    reasons.append(
                        "No previous observation exists for this resource."
                    )

                if missing_target:
                    reasons.append(
                        "Current target quantity is missing."
                    )

                if invalid_target:
                    reasons.append(
                        "Current target quantity is negative."
                    )

                if duplicate_resource_date:
                    reasons.append(
                        "Duplicate resource/date observations detected."
                    )

                if not reasons:
                    reasons.append(
                        "Previous history and current targets are available."
                    )

                feature_row = ResourceFeatureRow(
                    snapshotId=current.snapshotId,
                    resourceId=current.resourceId,
                    resourceName=current.resourceName,
                    resourceCode=current.resourceCode,
                    departmentCode=current.departmentCode,
                    snapshotDate=current.snapshotDate,

                    dayOfWeek=current.snapshotDate.weekday(),
                    dayOfMonth=current.snapshotDate.day,
                    month=current.snapshotDate.month,

                    previousAvailableQuantity=(
                        previous.availableQuantity
                        if previous else None
                    ),

                    previousInUseQuantity=(
                        previous.inUseQuantity
                        if previous else None
                    ),

                    previousTotalQuantity=(
                        previous.totalQuantity
                        if previous else None
                    ),

                    sevenDayAvailableQuantity=(
                        seven_day_record.availableQuantity
                        if seven_day_record else None
                    ),

                    sevenDayInUseQuantity=(
                        seven_day_record.inUseQuantity
                        if seven_day_record else None
                    ),

                    previousSevenObservationAverageInUse=(
                        mean(previous_in_use_values)
                        if previous_in_use_values else None
                    ),

                    previousSevenObservationAverageAvailable=(
                        mean(previous_available_values)
                        if previous_available_values else None
                    ),

                    targetAvailableQuantity=current.availableQuantity,
                    targetInUseQuantity=current.inUseQuantity,

                    qualityScore=current.qualityScore,
                    dataReliability=current.dataReliability,

                    trainingEligible=training_eligible,
                    eligibilityReason=" ".join(reasons),
                )

                feature_rows.append(feature_row)

        feature_rows.sort(
            key=lambda item: (
                item.resourceId,
                item.snapshotDate
            )
        )

        if duplicate_count:
            warnings.append(
                f"{duplicate_count} duplicate resource/date "
                "observation(s) were detected."
            )

        if not feature_rows:
            warnings.append(
                "No feature rows could be generated."
            )

        return feature_rows, duplicate_count, warnings