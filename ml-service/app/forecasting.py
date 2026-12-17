from collections import defaultdict
from datetime import datetime, timezone, timedelta
from math import sqrt

import numpy as np
import pandas as pd

from sklearn.ensemble import RandomForestRegressor
from sklearn.impute import SimpleImputer
from sklearn.metrics import mean_absolute_error, mean_squared_error
from sklearn.pipeline import Pipeline

from fastapi import HTTPException

from app.model_store import ModelStore
from app.resource_model_mapping import ResourceModelMappingService

from app.schemas import (
    ForecastEvaluationRequest,
    ForecastEvaluationResponse,
    ResourceForecastEvaluation,
    ForecastTrainingRequest,
    ForecastTrainingResponse,
    ResourceTrainingResult,
    ForecastPredictionRequest,
    ForecastPredictionResponse,
    ForecastHorizonRequest,
    ForecastHorizonResponse,
    ResourceDailyForecast,
)


class ForecastingService:

    MINIMUM_OBSERVATIONS = 10
    TEST_FRACTION = 0.20
    MAX_FORECAST_DAYS = 10

    FEATURE_COLUMNS = [
        "dayOfWeek",
        "dayOfMonth",
        "month",
        "previousAvailableQuantity",
        "previousInUseQuantity",
        "previousTotalQuantity",
        "sevenDayAvailableQuantity",
        "sevenDayInUseQuantity",
        "previousSevenObservationAverageInUse",
        "previousSevenObservationAverageAvailable",
    ]

    @staticmethod
    def _build_model():
        return Pipeline([
            ("imputer", SimpleImputer(strategy="median")),
            (
                "regressor",
                RandomForestRegressor(
                    n_estimators=100,
                    max_depth=6,
                    min_samples_leaf=2,
                    random_state=42,
                ),
            ),
        ])

    @staticmethod
    def _validate_mode(dataset_mode):
        try:
            return ModelStore.validate_dataset_mode(dataset_mode)
        except ValueError as exc:
            raise HTTPException(
                status_code=422,
                detail=str(exc),
            )

    @staticmethod
    def _get_feature_frame(rows):
        return pd.DataFrame([
            {
                column: getattr(row, column)
                for column in ForecastingService.FEATURE_COLUMNS
            }
            for row in rows
        ])

    @classmethod
    def evaluate(cls, request: ForecastEvaluationRequest):

        rows = request.featureRows

        eligible_rows = [
            row for row in rows
            if (
                row.trainingEligible
                and row.targetAvailableQuantity is not None
                and row.targetInUseQuantity is not None
                and row.previousAvailableQuantity is not None
                and row.previousInUseQuantity is not None
            )
        ]

        grouped = defaultdict(list)

        for row in eligible_rows:
            grouped[row.resourceId].append(row)

        evaluations = []
        warnings = []
        insufficient_count = 0
        evaluated_count = 0

        for resource_id, resource_rows in grouped.items():

            resource_rows.sort(
                key=lambda item: item.snapshotDate
            )

            total = len(resource_rows)
            first = resource_rows[0]

            if total < cls.MINIMUM_OBSERVATIONS:
                insufficient_count += 1

                evaluations.append(
                    ResourceForecastEvaluation(
                        resourceId=resource_id,
                        resourceName=first.resourceName,
                        resourceCode=first.resourceCode,
                        eligibleObservations=total,
                        trainingObservations=0,
                        testingObservations=0,
                        evaluationStatus="INSUFFICIENT_HISTORY",
                        message=(
                            f"At least {cls.MINIMUM_OBSERVATIONS} "
                            "eligible observations are required."
                        ),
                    )
                )
                continue

            test_count = max(
                2,
                int(np.ceil(total * cls.TEST_FRACTION)),
            )

            train_rows = resource_rows[:-test_count]
            test_rows = resource_rows[-test_count:]

            train_frame = cls._get_feature_frame(train_rows)
            test_frame = cls._get_feature_frame(test_rows)

            X_train = train_frame
            X_test = test_frame

            y_available_train = np.array([
                row.targetAvailableQuantity
                for row in train_rows
            ])

            y_in_use_train = np.array([
                row.targetInUseQuantity
                for row in train_rows
            ])

            y_available_test = np.array([
                row.targetAvailableQuantity
                for row in test_rows
            ])

            y_in_use_test = np.array([
                row.targetInUseQuantity
                for row in test_rows
            ])

            available_model = cls._build_model()
            available_model.fit(
                X_train,
                y_available_train,
            )

            in_use_model = cls._build_model()
            in_use_model.fit(
                X_train,
                y_in_use_train,
            )

            available_predictions = available_model.predict(X_test)
            in_use_predictions = in_use_model.predict(X_test)

            available_baseline = np.array([
                row.previousAvailableQuantity
                for row in test_rows
            ])

            in_use_baseline = np.array([
                row.previousInUseQuantity
                for row in test_rows
            ])

            evaluations.append(
                ResourceForecastEvaluation(
                    resourceId=resource_id,
                    resourceName=first.resourceName,
                    resourceCode=first.resourceCode,
                    eligibleObservations=total,
                    trainingObservations=len(train_rows),
                    testingObservations=len(test_rows),
                    evaluationStatus="EVALUATED",

                    availableQuantityMAE=round(
                        float(mean_absolute_error(
                            y_available_test,
                            available_predictions,
                        )),
                        4,
                    ),

                    availableQuantityRMSE=round(
                        sqrt(mean_squared_error(
                            y_available_test,
                            available_predictions,
                        )),
                        4,
                    ),

                    availableBaselineMAE=round(
                        float(mean_absolute_error(
                            y_available_test,
                            available_baseline,
                        )),
                        4,
                    ),

                    inUseQuantityMAE=round(
                        float(mean_absolute_error(
                            y_in_use_test,
                            in_use_predictions,
                        )),
                        4,
                    ),

                    inUseQuantityRMSE=round(
                        sqrt(mean_squared_error(
                            y_in_use_test,
                            in_use_predictions,
                        )),
                        4,
                    ),

                    inUseBaselineMAE=round(
                        float(mean_absolute_error(
                            y_in_use_test,
                            in_use_baseline,
                        )),
                        4,
                    ),

                    message=(
                        "Chronological evaluation completed. "
                        "Compare model errors against the baseline."
                    ),
                )
            )

            evaluated_count += 1

        if not rows:
            warnings.append("No feature rows were supplied.")

        if insufficient_count:
            warnings.append(
                f"{insufficient_count} resource(s) have insufficient "
                "history for evaluation."
            )

        warnings.append(
            "Evaluation is a chronological one-step-ahead test. "
            "It does not establish 10-day forecast accuracy."
        )

        return ForecastEvaluationResponse(
            totalFeatureRows=len(rows),
            eligibleFeatureRows=len(eligible_rows),
            evaluatedResources=evaluated_count,
            insufficientHistoryResources=insufficient_count,
            evaluations=evaluations,
            warnings=warnings,
            evaluatedAt=datetime.now(timezone.utc),
        )

    @classmethod
    def train(cls, request: ForecastTrainingRequest):

        mode = cls._validate_mode(request.datasetMode)

        eligible_rows = [
            row for row in request.featureRows
            if (
                row.trainingEligible
                and row.targetAvailableQuantity is not None
                and row.targetInUseQuantity is not None
                and row.previousAvailableQuantity is not None
                and row.previousInUseQuantity is not None
            )
        ]

        grouped = defaultdict(list)

        for row in eligible_rows:
            grouped[row.resourceId].append(row)

        results = []
        trained_count = 0
        skipped_count = 0
        training_time = datetime.now(timezone.utc)

        for resource_id, resource_rows in grouped.items():

            resource_rows.sort(
                key=lambda item: item.snapshotDate
            )

            first = resource_rows[0]

            if len(resource_rows) < cls.MINIMUM_OBSERVATIONS:
                skipped_count += 1

                results.append(
                    ResourceTrainingResult(
                        resourceId=resource_id,
                        resourceName=first.resourceName,
                        resourceCode=first.resourceCode,
                        trainingObservations=len(resource_rows),
                        trainingStatus="INSUFFICIENT_HISTORY",
                        modelSaved=False,
                        datasetMode=mode,
                        message=(
                            f"At least {cls.MINIMUM_OBSERVATIONS} "
                            "eligible observations are required."
                        ),
                    )
                )
                continue

            frame = cls._get_feature_frame(resource_rows)

            available_targets = np.array([
                row.targetAvailableQuantity
                for row in resource_rows
            ])

            in_use_targets = np.array([
                row.targetInUseQuantity
                for row in resource_rows
            ])

            available_model = cls._build_model()
            available_model.fit(
                frame,
                available_targets,
            )

            in_use_model = cls._build_model()
            in_use_model.fit(
                frame,
                in_use_targets,
            )

            version = ModelStore.generate_version()

            ModelStore.save_model(
                resource_id=resource_id,
                target="available",
                model=available_model,
                dataset_mode=mode,
                version=version,
            )

            ModelStore.save_model(
                resource_id=resource_id,
                target="in_use",
                model=in_use_model,
                dataset_mode=mode,
                version=version,
            )

            metadata = {
                "resourceName": first.resourceName,
                "resourceCode": first.resourceCode,
                "modelType": "RandomForestRegressor",
                "trainingTimestamp": training_time.isoformat(),
                "trainingObservations": len(resource_rows),
                "firstTrainingDate": str(
                    resource_rows[0].snapshotDate
                ),
                "lastTrainingDate": str(
                    resource_rows[-1].snapshotDate
                ),
                "featureColumns": cls.FEATURE_COLUMNS,
                "targets": [
                    "availableQuantity",
                    "inUseQuantity",
                ],
                "metrics": None,
                "status": "ACTIVE",
                "forecastMaximumDays": cls.MAX_FORECAST_DAYS,
                "notes": (
                    "Metrics are not attached to this training run. "
                    "Run chronological evaluation separately."
                ),
            }

            ModelStore.register_version(
                resource_id=resource_id,
                dataset_mode=mode,
                version=version,
                metadata=metadata,
            )

            trained_count += 1

            results.append(
                ResourceTrainingResult(
                    resourceId=resource_id,
                    resourceName=first.resourceName,
                    resourceCode=first.resourceCode,
                    trainingObservations=len(resource_rows),
                    trainingStatus="TRAINED",
                    modelSaved=True,
                    modelVersion=version,
                    datasetMode=mode,
                    message=(
                        "Both models were saved and registered "
                        "under the selected dataset mode."
                    ),
                )
            )

        return ForecastTrainingResponse(
            datasetMode=mode,
            totalFeatureRows=len(request.featureRows),
            eligibleFeatureRows=len(eligible_rows),
            trainedResources=trained_count,
            skippedResources=skipped_count,
            results=results,
            trainedAt=training_time,
        )

    @classmethod
    def _load_models(cls, resource_id, resource_code, dataset_mode):

        mode = cls._validate_mode(dataset_mode)

        mapping = ResourceModelMappingService.resolve_model_resource(
            resource_code
        )

        synthetic_resource_id = mapping["syntheticResourceId"]
        model_training_mode = mapping["modelTrainingMode"]
        version = mapping["modelVersion"]

        available_model = ModelStore.load_model(
            synthetic_resource_id,
            "available",
            model_training_mode,
            version,
        )

        in_use_model = ModelStore.load_model(
            synthetic_resource_id,
            "in_use",
            model_training_mode,
            version,
        )

        if available_model is None or in_use_model is None:
            raise HTTPException(
                status_code=404,
                detail={
                    "status": "MODEL_NOT_AVAILABLE",
                    "genuineResourceId": resource_id,
                    "genuineResourceCode": resource_code,
                    "syntheticResourceId": synthetic_resource_id,
                    "datasetMode": mode,
                    "modelTrainingMode": model_training_mode,
                    "modelVersion": version,
                    "message": (
                        "One or more mapped synthetic model files "
                        "are missing."
                    ),
                },
            )

        return available_model, in_use_model, version

    @classmethod
    def predict(cls, request: ForecastPredictionRequest):

        row = request.featureRow
        mode = cls._validate_mode(request.datasetMode)

        available_model, in_use_model, version = cls._load_models(
            row.resourceId,
            row.resourceCode,
            mode,
        )

        if (
            row.previousTotalQuantity is None
            or row.previousTotalQuantity <= 0
        ):
            raise HTTPException(
                status_code=422,
                detail="A positive total quantity is required.",
            )

        if (
            row.previousAvailableQuantity is None
            or row.previousInUseQuantity is None
        ):
            raise HTTPException(
                status_code=422,
                detail="Latest available and in-use quantities are required.",
            )

        input_frame = pd.DataFrame([{
            column: getattr(row, column)
            for column in cls.FEATURE_COLUMNS
        }])

        total = float(row.previousTotalQuantity)

        available_raw = float(
            available_model.predict(input_frame)[0]
        )

        in_use_raw = float(
            in_use_model.predict(input_frame)[0]
        )

        predicted_in_use = min(
            max(in_use_raw, 0.0),
            total,
        )

        predicted_available = min(
            max(available_raw, 0.0),
            total - predicted_in_use,
        )

        return ForecastPredictionResponse(
            resourceId=row.resourceId,
            resourceName=row.resourceName,
            resourceCode=row.resourceCode,
            datasetMode=mode,
            modelVersion=version,
            lastObservedDate=row.snapshotDate - timedelta(days=1),
            forecastDate=row.snapshotDate,
            predictedAvailableQuantity=round(
                predicted_available, 2
            ),
            predictedInUseQuantity=round(
                predicted_in_use, 2
            ),
            assumedTotalQuantity=total,
            modelType="RandomForestRegressor",
            predictionStatus="MODEL_PREDICTION",
            warning=(
                "Total capacity is assumed unchanged. "
                "Predictions are estimates, not confirmed availability."
            ),
            generatedAt=datetime.now(timezone.utc),
        )

    @classmethod
    def predict_horizon(cls, request: ForecastHorizonRequest):

        row = request.featureRow
        mode = cls._validate_mode(request.datasetMode)

        if not 1 <= request.forecastDays <= cls.MAX_FORECAST_DAYS:
            raise HTTPException(
                status_code=422,
                detail="Forecast horizon must be between 1 and 10 days.",
            )

        available_model, in_use_model, version = cls._load_models(
            row.resourceId,
            row.resourceCode,
            mode,
        )

        if (
            row.previousTotalQuantity is None
            or row.previousTotalQuantity <= 0
        ):
            raise HTTPException(
                status_code=422,
                detail="A positive total quantity is required.",
            )

        if (
            row.previousAvailableQuantity is None
            or row.previousInUseQuantity is None
        ):
            raise HTTPException(
                status_code=422,
                detail="Latest available and in-use quantities are required.",
            )

        total = float(row.previousTotalQuantity)

        actual_available = float(row.previousAvailableQuantity)
        actual_total = float(row.previousTotalQuantity)

        previous_available = max(
            0.0,
            actual_available,
        )

        previous_in_use = max(
            0.0,
            float(row.previousInUseQuantity),
        )

        previous_in_use = min(previous_in_use, total)

        previous_available = min(
            previous_available,
            total - previous_in_use,
        )

        available_history = [previous_available] * 7
        in_use_history = [previous_in_use] * 7

        generated_by_date = {}
        forecasts = []
        warnings = []

        minimum_available = None
        minimum_date = None
        threshold_breach_date = None
        exhaustion_date = None

        for step in range(request.forecastDays):

            forecast_date = row.snapshotDate + timedelta(days=step)

            if step == 0:
                feature_values = {
                    column: getattr(row, column)
                    for column in cls.FEATURE_COLUMNS
                }
            else:
                seven_day_date = forecast_date - timedelta(days=7)

                seven_day_values = generated_by_date.get(
                    seven_day_date
                )

                feature_values = {
                    "dayOfWeek": forecast_date.weekday(),
                    "dayOfMonth": forecast_date.day,
                    "month": forecast_date.month,

                    "previousAvailableQuantity": previous_available,
                    "previousInUseQuantity": previous_in_use,
                    "previousTotalQuantity": total,

                    "sevenDayAvailableQuantity": (
                        seven_day_values[0]
                        if seven_day_values
                        else row.sevenDayAvailableQuantity
                    ),

                    "sevenDayInUseQuantity": (
                        seven_day_values[1]
                        if seven_day_values
                        else row.sevenDayInUseQuantity
                    ),

                    "previousSevenObservationAverageInUse": float(
                        np.mean(in_use_history[-7:])
                    ),

                    "previousSevenObservationAverageAvailable": float(
                        np.mean(available_history[-7:])
                    ),
                }

            input_frame = pd.DataFrame([feature_values])

            available_raw = float(
                available_model.predict(input_frame)[0]
            )

            in_use_raw = float(
                in_use_model.predict(input_frame)[0]
            )

            predicted_in_use = min(
                max(in_use_raw, 0.0),
                total,
            )

            predicted_available = min(
                max(available_raw, 0.0),
                total - predicted_in_use,
            )

            predicted_unavailable = max(
                0.0,
                total - predicted_available - predicted_in_use,
            )

            availability_percentage = (
                predicted_available / total
            ) * 100.0

            if availability_percentage <= 5:
                risk_level = "CRITICAL"
            elif availability_percentage <= 10:
                risk_level = "HIGH"
            elif (
                availability_percentage
                < request.safetyThresholdPercentage
            ):
                risk_level = "MEDIUM"
            else:
                risk_level = "NORMAL"

            forecasts.append(
                ResourceDailyForecast(
                    forecastDate=forecast_date,
                    predictedAvailableQuantity=round(
                        predicted_available, 2
                    ),
                    predictedInUseQuantity=round(
                        predicted_in_use, 2
                    ),
                    predictedUnavailableQuantity=round(
                        predicted_unavailable, 2
                    ),
                    assumedTotalQuantity=round(total, 2),
                    availabilityPercentage=round(
                        availability_percentage, 2
                    ),
                    riskLevel=risk_level,
                )
            )

            generated_by_date[forecast_date] = (
                predicted_available,
                predicted_in_use,
            )

            available_history.append(predicted_available)
            in_use_history.append(predicted_in_use)

            if (
                minimum_available is None
                or predicted_available < minimum_available
            ):
                minimum_available = predicted_available
                minimum_date = forecast_date

            if (
                threshold_breach_date is None
                and availability_percentage
                < request.safetyThresholdPercentage
            ):
                threshold_breach_date = forecast_date

            if (
                exhaustion_date is None
                and predicted_available <= 0.000001
            ):
                exhaustion_date = forecast_date

            previous_available = predicted_available
            previous_in_use = predicted_in_use

        first_available = forecasts[0].predictedAvailableQuantity
        last_available = forecasts[-1].predictedAvailableQuantity

        if last_available > first_available + 0.01:
            availability_trend = "IMPROVING_AVAILABILITY"
        elif last_available < first_available - 0.01:
            availability_trend = "DECLINING_AVAILABILITY"
        else:
            availability_trend = "STABLE_AVAILABILITY"
        warnings.append(
            "This is a recursive forecast. Uncertainty can increase "
            "with each predicted day."
        )

        warnings.append(
            "Total capacity is assumed unchanged during this forecast."
        )

        warnings.append(
            "The model predicts available and in-use quantities. "
            "Unavailable quantity is calculated as the remaining capacity."
        )

        warnings.append(
            "The forecast is an estimate, not confirmed hospital availability."
        )

        if exhaustion_date is None:
            warnings.append(
                "No exhaustion date was reached within the requested "
                "forecast horizon. Exhaustion beyond this horizon is unknown."
            )

        return ForecastHorizonResponse(
            resourceId=row.resourceId,
            resourceName=row.resourceName,
            resourceCode=row.resourceCode,
            datasetMode=mode,
            modelVersion=version,

            lastObservedDate=row.snapshotDate - timedelta(days=1),

            lastObservedAvailableQuantity=round(
                actual_available, 2
            ),
            lastObservedTotalQuantity=round(
                actual_total, 2
            ),

            forecastStartDate=forecasts[0].forecastDate,
            forecastEndDate=forecasts[-1].forecastDate,

            forecastDays=request.forecastDays,
            safetyThresholdPercentage=request.safetyThresholdPercentage,

            minimumPredictedAvailableQuantity=round(
                float(minimum_available or 0.0), 2
            ),

            minimumAvailabilityDate=minimum_date,
            firstSafetyThresholdBreachDate=threshold_breach_date,
            estimatedExhaustionDate=exhaustion_date,

            demandTrend=availability_trend,
            dailyForecasts=forecasts,

            modelType="RandomForestRegressor",
            predictionStatus="RECURSIVE_MODEL_FORECAST",

            warnings=warnings,
            generatedAt=datetime.now(timezone.utc),
        )