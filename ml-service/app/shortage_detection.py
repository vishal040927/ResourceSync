
from datetime import datetime, time, timezone

from fastapi import HTTPException

from app.shortage_schemas import (
    ShortageAssessmentRequest,
    ShortageAssessmentResponse,
    ResourceShortageAssessment,
)


class ShortageDetectionService:

    CRITICAL_THRESHOLD = 5.0
    HIGH_THRESHOLD = 10.0
    DEFAULT_SAFETY_THRESHOLD = 20.0

    FORECAST_HORIZON_DAYS = 10

    @classmethod
    def assess(
        cls,
        request: ShortageAssessmentRequest,
    ) -> ShortageAssessmentResponse:

        if not request.predictions and not request.horizonForecasts:
            raise HTTPException(
                status_code=422,
                detail="At least one prediction or horizon forecast is required.",
            )

        resource_ids = [
            item.resourceId for item in request.predictions
        ]

        resource_ids.extend(
            item.resourceId for item in request.horizonForecasts
        )

        if len(resource_ids) != len(set(resource_ids)):
            raise HTTPException(
                status_code=422,
                detail="Duplicate resource IDs are not allowed across assessment inputs.",
            )

        assessments = []

        for prediction in request.predictions:
            assessments.append(
                cls._assess_prediction(prediction)
            )

        for forecast in request.horizonForecasts:
            assessments.append(
                cls._assess_horizon(forecast)
            )

        counts = {
            "NORMAL": 0,
            "MEDIUM": 0,
            "HIGH": 0,
            "CRITICAL": 0,
            "INSUFFICIENT_DATA": 0,
        }

        for item in assessments:
            counts[item.riskLevel] = (
                counts.get(item.riskLevel, 0) + 1
            )

        return ShortageAssessmentResponse(
            totalResourcesAssessed=len(assessments),
            normalRiskResources=counts["NORMAL"],
            mediumRiskResources=counts["MEDIUM"],
            highRiskResources=counts["HIGH"],
            criticalRiskResources=counts["CRITICAL"],
            insufficientDataResources=counts["INSUFFICIENT_DATA"],
            assessments=assessments,
            thresholdDescription=[
                "NORMAL: no safety-threshold breach predicted within the forecast horizon.",
                "MEDIUM: first predicted safety-threshold breach is 6–10 days away.",
                "HIGH: first predicted safety-threshold breach is 3–5 days away.",
                "CRITICAL: resource is already below the safety threshold or the first predicted breach is within 0–2 days.",
                "INSUFFICIENT_DATA: valid capacity or forecast data is unavailable.",
                "Already-below-threshold classification uses the latest actual observed available and total quantities.",
                "Risk classification for future horizon forecasts is based on time until the first predicted safety-threshold breach.",
                "Recovery window is estimated from predicted availability returning to the safety threshold.",
                "Recovery is not guaranteed and must be verified against subsequent actual observations.",
            ],
            assessmentMethod=(
                "Rule-based shortage assessment using the latest actual "
                "observation and model-predicted available quantities. "
                "A resource already below its safety threshold is classified "
                "as CRITICAL immediately. Future multi-day horizon risk is "
                "classified by the number of days until the first predicted "
                "safety-threshold breach. Total capacity is assumed unchanged. "
                "Intervention quantity is a mathematical estimate, "
                "not a confirmed transfer. Recovery window is estimated "
                "from the forecast and is not a confirmed operational recovery."
            ),
        )

    @classmethod
    def _risk_level(
        cls,
        availability_percentage: float,
        safety_threshold: float,
    ) -> str:

        if availability_percentage <= cls.CRITICAL_THRESHOLD:
            return "CRITICAL"

        if availability_percentage <= cls.HIGH_THRESHOLD:
            return "HIGH"

        if availability_percentage < safety_threshold:
            return "MEDIUM"

        return "NORMAL"

    @classmethod
    def _horizon_risk_level(
        cls,
        first_breach,
        last_observed_date,
        worst_percentage: float,
        safety_threshold: float,
        minimum_availability_date,
    ) -> tuple[str, int | None]:

        event_date = first_breach

        if (
            event_date is None
            and worst_percentage < safety_threshold
        ):
            event_date = minimum_availability_date

        if event_date is None:
            return "NORMAL", None

        days_until_breach = (
            event_date - last_observed_date
        ).days

        if days_until_breach <= 2:
            return "CRITICAL", max(days_until_breach, 0)

        if days_until_breach <= 5:
            return "HIGH", days_until_breach

        if days_until_breach <= cls.FORECAST_HORIZON_DAYS:
            return "MEDIUM", days_until_breach

        return "NORMAL", days_until_breach

    @classmethod
    def _assess_prediction(
        cls,
        prediction,
    ) -> ResourceShortageAssessment:

        total = prediction.assumedTotalQuantity
        available = prediction.predictedAvailableQuantity
        in_use = prediction.predictedInUseQuantity

        if (
            total is None
            or total <= 0
            or available < 0
            or in_use < 0
            or available + in_use > total + 0.0001
        ):
            return cls._insufficient_data(
                prediction.resourceId,
                prediction.resourceName,
                prediction.resourceCode,
                "Prediction contains invalid quantity or capacity data.",
            )

        percentage = (available / total) * 100.0

        risk_level = cls._risk_level(
            percentage,
            cls.DEFAULT_SAFETY_THRESHOLD,
        )

        required_quantity = cls._minimum_intervention(
            available,
            total,
            cls.DEFAULT_SAFETY_THRESHOLD,
        )

        return ResourceShortageAssessment(
            resourceId=prediction.resourceId,
            resourceName=prediction.resourceName,
            resourceCode=prediction.resourceCode,
            forecastDate=datetime.combine(
                prediction.forecastDate,
                time.min,
                tzinfo=timezone.utc,
            ),
            predictedAvailableQuantity=available,
            predictedInUseQuantity=in_use,
            assumedTotalQuantity=total,
            availabilityPercentage=round(percentage, 2),
            riskScore=round(100.0 - percentage, 2),
            riskLevel=risk_level,
            riskReason=cls._risk_reason(
                risk_level,
                percentage,
            ),
            recommendedAttention=cls._recommended_attention(
                risk_level,
            ),
            safetyThresholdPercentage=cls.DEFAULT_SAFETY_THRESHOLD,
            minimumInterventionQuantity=required_quantity,
            interventionRequired=required_quantity > 0,
            interventionCalculationStatus="ESTIMATED_QUANTITY_ONLY",
            recoveryWindowDays=None,
            estimatedRecoveryDate=None,
            recoveryStatus="NOT_CALCULATED",
        )

    @classmethod
    def _assess_horizon(
        cls,
        forecast,
    ) -> ResourceShortageAssessment:

        daily_forecasts = forecast.dailyForecasts

        if not daily_forecasts:
            return cls._insufficient_data(
                forecast.resourceId,
                forecast.resourceName,
                forecast.resourceCode,
                "No daily forecast records were supplied.",
            )

        total = daily_forecasts[0].assumedTotalQuantity

        if total is None or total <= 0:
            return cls._insufficient_data(
                forecast.resourceId,
                forecast.resourceName,
                forecast.resourceCode,
                "Forecast horizon has no valid total capacity.",
            )

        # Validate the latest actual observation.
        actual_available = forecast.lastObservedAvailableQuantity
        actual_total = forecast.lastObservedTotalQuantity

        if (
            actual_total is None
            or actual_total <= 0
            or actual_available is None
            or actual_available < 0
            or actual_available > actual_total + 0.0001
        ):
            return cls._insufficient_data(
                forecast.resourceId,
                forecast.resourceName,
                forecast.resourceCode,
                "Latest actual observation contains invalid available or total quantity data.",
            )

        # Ensure forecast and actual observation use compatible capacity.
        if abs(actual_total - total) > 0.05:
            return cls._insufficient_data(
                forecast.resourceId,
                forecast.resourceName,
                forecast.resourceCode,
                "Actual observed capacity and forecast capacity do not match.",
            )

        # Validate every daily forecast.
        for daily in daily_forecasts:

            if (
                daily.assumedTotalQuantity <= 0
                or daily.predictedAvailableQuantity < 0
                or daily.predictedInUseQuantity < 0
                or daily.predictedUnavailableQuantity < 0
                or abs(
                    daily.assumedTotalQuantity
                    - daily.predictedAvailableQuantity
                    - daily.predictedInUseQuantity
                    - daily.predictedUnavailableQuantity
                ) > 0.05
            ):
                return cls._insufficient_data(
                    forecast.resourceId,
                    forecast.resourceName,
                    forecast.resourceCode,
                    "A daily forecast contains invalid quantity values.",
                )

        # Find the day with the lowest predicted availability.
        worst_day = min(
            daily_forecasts,
            key=lambda item: item.availabilityPercentage,
        )

        worst_percentage = (
            worst_day.predictedAvailableQuantity / total
        ) * 100.0

        safety_threshold = forecast.safetyThresholdPercentage

        # Calculate actual availability from the latest real observation.
        actual_percentage = (
            actual_available / actual_total
        ) * 100.0

        # A resource already below the threshold must be Critical.
        already_below_threshold = (
            actual_percentage < safety_threshold
        )

        first_breach = forecast.firstSafetyThresholdBreachDate
        exhaustion_date = forecast.estimatedExhaustionDate

        if already_below_threshold:

            risk_level = "CRITICAL"
            crisis_window = 0

            # Use actual observed quantity for intervention estimation.
            intervention_available = actual_available

        else:

            risk_level, crisis_window = cls._horizon_risk_level(
                first_breach=first_breach,
                last_observed_date=forecast.lastObservedDate,
                worst_percentage=worst_percentage,
                safety_threshold=safety_threshold,
                minimum_availability_date=forecast.minimumAvailabilityDate,
            )

            intervention_available = (
                forecast.minimumPredictedAvailableQuantity
            )

        # Minimum intervention estimate.
        minimum_quantity = cls._minimum_intervention(
            intervention_available,
            total,
            safety_threshold,
        )

        warnings = list(forecast.warnings or [])

        if already_below_threshold:

            warnings.append(
                f"CRITICAL: latest actual observation is already below "
                f"the safety threshold. Actual availability is "
                f"{actual_available:.2f} out of {actual_total:.2f} "
                f"({actual_percentage:.2f}%). Immediate attention is required."
            )

            warnings.append(
                "The resource remains classified as CRITICAL even if "
                "the model predicts improved availability in future days."
            )

        elif first_breach is None:

            if worst_percentage < safety_threshold:
                warnings.append(
                    "The minimum predicted availability is below the "
                    "safety threshold, but the forecast did not provide "
                    "a first breach date. The minimum availability date "
                    "was used for risk classification."
                )
            else:
                warnings.append(
                    "No safety-threshold breach was predicted within this "
                    "forecast horizon. Conditions beyond the horizon are unknown."
                )

        if exhaustion_date is None:
            warnings.append(
                "No exhaustion date was predicted within this forecast horizon."
            )

        if forecast.forecastDays > 1:
            warnings.append(
                "Horizon risk is based on the latest actual observation "
                "and the first predicted safety-threshold breach. "
                "Recursive forecast uncertainty can increase over time."
            )

        # Select the event date for alert creation.
        if already_below_threshold:

            risk_event_date = forecast.lastObservedDate

        elif first_breach is not None:

            risk_event_date = first_breach

        else:

            risk_event_date = forecast.minimumAvailabilityDate

        # Determine the date from which recovery should be evaluated.
        recovery_trigger_date = first_breach

        if (
            recovery_trigger_date is None
            and worst_percentage < safety_threshold
        ):
            recovery_trigger_date = forecast.minimumAvailabilityDate

        # Calculate the forecast-based recovery window.
        (
            recovery_window_days,
            estimated_recovery_date,
            recovery_status,
        ) = cls._calculate_recovery_window(
            daily_forecasts=daily_forecasts,
            last_observed_date=forecast.lastObservedDate,
            safety_threshold=safety_threshold,
            trigger_date=recovery_trigger_date,
            already_below_threshold=already_below_threshold,
        )

        if recovery_status == "NOT_PREDICTED_WITHIN_HORIZON":
            warnings.append(
                "Recovery to the safety threshold was not predicted "
                "within the available forecast horizon. Recovery beyond "
                "this horizon is unknown."
            )

        elif recovery_status == "RECOVERY_PREDICTED":
            warnings.append(
                f"Forecast-based recovery is estimated in "
                f"{recovery_window_days} day(s). "
                "This must be verified using subsequent actual observations."
            )

        if already_below_threshold:

            risk_reason = (
                f"CRITICAL shortage risk: latest actual hospital observation "
                f"is already below the {safety_threshold:.2f}% safety "
                f"threshold. Actual availability is "
                f"{actual_percentage:.2f}% "
                f"({actual_available:.2f} available out of "
                f"{actual_total:.2f} total)."
            )

        else:

            risk_reason = cls._horizon_risk_reason(
                risk_level,
                worst_percentage,
                crisis_window,
            )

        return ResourceShortageAssessment(
            resourceId=forecast.resourceId,
            resourceName=forecast.resourceName,
            resourceCode=forecast.resourceCode,
            forecastDate=datetime.combine(
                risk_event_date,
                time.min,
                tzinfo=timezone.utc,
            ),
            predictedAvailableQuantity=worst_day.predictedAvailableQuantity,
            predictedInUseQuantity=worst_day.predictedInUseQuantity,
            assumedTotalQuantity=total,
            availabilityPercentage=round(worst_percentage, 2),
            riskScore=round(100.0 - worst_percentage, 2),
            riskLevel=risk_level,
            riskReason=risk_reason,
            recommendedAttention=cls._recommended_attention(
                risk_level,
            ),
            crisisPreventionWindowDays=crisis_window,
            firstSafetyThresholdBreachDate=(
                datetime.combine(
                    first_breach,
                    time.min,
                    tzinfo=timezone.utc,
                )
                if first_breach else None
            ),
            estimatedExhaustionDate=(
                datetime.combine(
                    exhaustion_date,
                    time.min,
                    tzinfo=timezone.utc,
                )
                if exhaustion_date else None
            ),
            safetyThresholdPercentage=safety_threshold,
            minimumInterventionQuantity=minimum_quantity,
            interventionRequired=minimum_quantity > 0,
            interventionCalculationStatus="ESTIMATED_QUANTITY_ONLY",

            # Recovery window fields.
            recoveryWindowDays=recovery_window_days,
            estimatedRecoveryDate=(
                datetime.combine(
                    estimated_recovery_date,
                    time.min,
                    tzinfo=timezone.utc,
                )
                if estimated_recovery_date else None
            ),
            recoveryStatus=recovery_status,

            minimumPredictedAvailableQuantity=(
                forecast.minimumPredictedAvailableQuantity
            ),
            minimumAvailabilityDate=datetime.combine(
                forecast.minimumAvailabilityDate,
                time.min,
                tzinfo=timezone.utc,
            ),
            demandTrend=forecast.demandTrend,
            modelVersion=forecast.modelVersion,
            forecastDays=forecast.forecastDays,
            forecastWarnings=warnings,
        )

    @classmethod
    def _calculate_recovery_window(
        cls,
        daily_forecasts,
        last_observed_date,
        safety_threshold: float,
        trigger_date,
        already_below_threshold: bool,
    ):

        # No shortage or threshold breach means recovery is not required.
        if not already_below_threshold and trigger_date is None:
            return None, None, "NOT_REQUIRED"

        for daily in daily_forecasts:

            if already_below_threshold:
                eligible_recovery_day = True
            else:
                # Recovery must occur after the predicted breach.
                eligible_recovery_day = (
                    daily.forecastDate > trigger_date
                )

            if (
                eligible_recovery_day
                and daily.availabilityPercentage >= safety_threshold
            ):

                recovery_days = (
                    daily.forecastDate - last_observed_date
                ).days

                return (
                    max(recovery_days, 0),
                    daily.forecastDate,
                    "RECOVERY_PREDICTED",
                )

        return (
            None,
            None,
            "NOT_PREDICTED_WITHIN_HORIZON",
        )

    @staticmethod
    def _minimum_intervention(
        available: float,
        total: float,
        safety_threshold: float,
    ) -> float:

        if total <= 0:
            return 0.0

        target_available = (
            total * safety_threshold
        ) / 100.0

        required = max(
            target_available - available,
            0.0,
        )

        return round(required, 2)

    @staticmethod
    def _horizon_risk_reason(
        risk_level: str,
        availability_percentage: float,
        days_until_breach: int | None,
    ) -> str:

        if risk_level == "NORMAL":
            return (
                "No safety-threshold breach is predicted within "
                "the available forecast horizon."
            )

        if days_until_breach is not None:
            return (
                f"{risk_level} shortage risk: the safety threshold is "
                f"expected to be breached in {days_until_breach} day(s). "
                f"Minimum predicted availability is "
                f"{availability_percentage:.2f}%."
            )

        return (
            f"{risk_level} shortage risk: minimum predicted availability "
            f"is {availability_percentage:.2f}%."
        )

    @staticmethod
    def _risk_reason(
        risk_level: str,
        availability_percentage: float,
    ) -> str:

        if risk_level == "CRITICAL":
            return (
                f"Critical availability: {availability_percentage:.2f}%."
            )

        if risk_level == "HIGH":
            return (
                f"High shortage risk: {availability_percentage:.2f}% availability."
            )

        if risk_level == "MEDIUM":
            return (
                f"Availability is below the safety threshold: "
                f"{availability_percentage:.2f}%."
            )

        return (
            f"Availability is currently within the configured safety "
            f"threshold: {availability_percentage:.2f}%."
        )

    @staticmethod
    def _recommended_attention(
        risk_level: str,
    ) -> str:

        recommendations = {
            "CRITICAL": (
                "Immediate hospital administrator attention is required. "
                "Verify the observation and assess urgent corrective action."
            ),
            "HIGH": (
                "Urgent review is recommended. Check resource demand and "
                "available operational alternatives."
            ),
            "MEDIUM": (
                "Plan preventive action and monitor the next forecast updates."
            ),
            "NORMAL": (
                "Continue routine monitoring."
            ),
        }

        return recommendations.get(
            risk_level,
            "Review the resource data.",
        )

    @staticmethod
    def _insufficient_data(
        resource_id: int,
        resource_name: str,
        resource_code: str,
        reason: str,
    ) -> ResourceShortageAssessment:

        return ResourceShortageAssessment(
            resourceId=resource_id,
            resourceName=resource_name,
            resourceCode=resource_code,
            predictedAvailableQuantity=0.0,
            predictedInUseQuantity=0.0,
            assumedTotalQuantity=None,
            availabilityPercentage=None,
            riskScore=None,
            riskLevel="INSUFFICIENT_DATA",
            riskReason=reason,
            recommendedAttention=(
                "Verify the latest hospital observation and resource capacity. "
                "Do not treat missing data as a zero-availability prediction."
            ),
            interventionRequired=False,
            interventionCalculationStatus="NOT_CALCULATED",
            recoveryWindowDays=None,
            estimatedRecoveryDate=None,
            recoveryStatus="NOT_CALCULATED",
        )
