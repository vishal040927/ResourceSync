
from collections import Counter
from datetime import datetime, timezone

from fastapi import HTTPException

from app.schemas import (
    DatasetValidationRequest,
    DatasetValidationResponse,
    DatasetFeatureResponse,
    ForecastEvaluationRequest,
    ForecastTrainingRequest,
    ForecastPredictionRequest,
    ForecastHorizonRequest,
    ModelVersionListResponse,
)

from app.feature_engineering import FeatureEngineeringService
from app.forecasting import ForecastingService
from app.model_store import ModelStore
from app.evaluation_history import EvaluationHistoryStore


class DatasetValidationService:

    @staticmethod
    def validate(request: DatasetValidationRequest):

        observations = request.observations
        warnings = []

        if not observations:
            return DatasetValidationResponse(
                totalObservations=0,
                uniqueResources=0,
                earliestSnapshotDate=None,
                latestSnapshotDate=None,
                observationsWithMissingQuantities=0,
                observationsWithInvalidQuantities=0,
                resourcesWithHistoricalRecords=0,
                resourcesWithInsufficientHistory=0,
                readyForTraining=False,
                warnings=["No observations were supplied."],
                validatedAt=datetime.now(timezone.utc),
            )

        dates = [item.snapshotDate for item in observations]

        missing_count = 0
        invalid_count = 0
        resource_counts = Counter()

        for item in observations:

            resource_counts[item.resourceId] += 1

            quantities = [
                item.totalQuantity,
                item.availableQuantity,
                item.inUseQuantity,
                item.unavailableQuantity,
            ]

            if any(value is None for value in quantities):
                missing_count += 1
                continue

            if any(value < 0 for value in quantities):
                invalid_count += 1
                continue

            quantity_sum = (
                item.availableQuantity
                + item.inUseQuantity
                + item.unavailableQuantity
            )

            if abs(item.totalQuantity - quantity_sum) > 0.0001:
                invalid_count += 1

        unique_resources = len(resource_counts)

        resources_with_history = sum(
            1 for count in resource_counts.values()
            if count >= 2
        )

        resources_without_history = (
            unique_resources - resources_with_history
        )

        if missing_count:
            warnings.append(
                f"{missing_count} observation(s) have missing quantities."
            )

        if invalid_count:
            warnings.append(
                f"{invalid_count} observation(s) have invalid quantities."
            )

        if resources_without_history:
            warnings.append(
                f"{resources_without_history} resource(s) have "
                "fewer than two historical observations."
            )

        ready = (
            len(observations) >= 30
            and missing_count == 0
            and invalid_count == 0
            and resources_without_history == 0
        )

        return DatasetValidationResponse(
            totalObservations=len(observations),
            uniqueResources=unique_resources,
            earliestSnapshotDate=min(dates),
            latestSnapshotDate=max(dates),
            observationsWithMissingQuantities=missing_count,
            observationsWithInvalidQuantities=invalid_count,
            resourcesWithHistoricalRecords=resources_with_history,
            resourcesWithInsufficientHistory=resources_without_history,
            readyForTraining=ready,
            warnings=warnings,
            validatedAt=datetime.now(timezone.utc),
        )


class DatasetFeatureService:

    @staticmethod
    def generate(request: DatasetValidationRequest):

        observations = request.observations

        feature_rows, duplicate_count, warnings = (
            FeatureEngineeringService.generate_features(
                observations
            )
        )

        eligible_count = sum(
            1 for row in feature_rows
            if row.trainingEligible
        )

        unique_resources = len({
            item.resourceId for item in observations
        })

        return DatasetFeatureResponse(
            totalObservations=len(observations),
            generatedFeatureRows=len(feature_rows),
            trainingEligibleRows=eligible_count,
            excludedRows=len(feature_rows) - eligible_count,
            uniqueResources=unique_resources,
            duplicateResourceDates=duplicate_count,
            featureRows=feature_rows,
            warnings=warnings,
            generatedAt=datetime.now(timezone.utc),
        )


class ForecastEvaluationService:

    @staticmethod
    def evaluate(request: ForecastEvaluationRequest):

        # Chronological evaluation trains temporary holdout models.
        # Its metrics must not overwrite active model metadata.
        response = ForecastingService.evaluate(request)

        try:
            mode = ModelStore.validate_dataset_mode(
                request.datasetMode
            )
        except ValueError as exc:
            raise HTTPException(
                status_code=422,
                detail=str(exc),
            )

        response.warnings.append(
            "Chronological holdout metrics are stored as historical "
            "evaluation results only; active model metadata was not changed."
        )

        response.warnings.append(
            "This evaluation does not measure the active model version "
            "because the holdout model uses a different training partition."
        )

        try:
            response_data = response.model_dump(mode="json")

            report = {
                **response_data,
                "datasetMode": mode,
                "evaluationMethod": "CHRONOLOGICAL_HOLDOUT",
                "metricsAttachedResources": 0,
                "metricsSkippedResources": 0,
                "activeModelMetricsUpdated": False,
                "evaluationIsActiveModelValidation": False,
                "resourceModelVersions": [],
            }

            saved_report = EvaluationHistoryStore.save_report(
                report
            )

            response.warnings.append(
                "Evaluation history ID: "
                + saved_report["evaluationId"]
            )

        except Exception as exc:
            raise HTTPException(
                status_code=500,
                detail=(
                    "Evaluation completed, but the historical "
                    f"report could not be saved: {str(exc)}"
                ),
            )

        return response


class ForecastTrainingService:

    @staticmethod
    def train(request: ForecastTrainingRequest):
        return ForecastingService.train(request)


class ForecastPredictionService:

    @staticmethod
    def predict(request: ForecastPredictionRequest):
        return ForecastingService.predict(request)


class ForecastHorizonService:

    @staticmethod
    def predict(request: ForecastHorizonRequest):
        return ForecastingService.predict_horizon(request)


class ForecastBatchPredictionService:

    @staticmethod
    def predict(requests: list[ForecastPredictionRequest]):

        if not requests:
            raise HTTPException(
                status_code=422,
                detail="At least one prediction request is required.",
            )

        resource_ids = [
            item.featureRow.resourceId
            for item in requests
        ]

        if len(resource_ids) != len(set(resource_ids)):
            raise HTTPException(
                status_code=422,
                detail="Duplicate resource IDs are not allowed.",
            )

        results = []

        for request in requests:
            results.append(
                ForecastingService.predict(request)
            )

        return results


class ModelManagementService:

    @staticmethod
    def _validate_mode(dataset_mode):
        try:
            return ModelStore.validate_dataset_mode(dataset_mode)
        except ValueError as exc:
            raise HTTPException(
                status_code=422,
                detail=str(exc),
            )

    @classmethod
    def get_resource_model(
        cls,
        resource_id,
        dataset_mode,
    ):
        mode = cls._validate_mode(dataset_mode)

        metadata = ModelStore.get_model_metadata(
            resource_id,
            mode,
        )

        if metadata is None:
            raise HTTPException(
                status_code=404,
                detail={
                    "status": "MODEL_NOT_AVAILABLE",
                    "resourceId": resource_id,
                    "datasetMode": mode,
                },
            )

        return metadata

    @classmethod
    def get_resource_versions(
        cls,
        resource_id,
        dataset_mode,
    ):
        mode = cls._validate_mode(dataset_mode)

        versions = ModelStore.list_model_versions(
            resource_id,
            mode,
        )

        active_version = ModelStore.get_active_version(
            resource_id,
            mode,
        )

        return ModelVersionListResponse(
            resourceId=resource_id,
            datasetMode=mode,
            activeVersion=active_version,
            versions=versions,
        )

    @classmethod
    def list_models(cls, dataset_mode):
        mode = cls._validate_mode(dataset_mode)

        return ModelStore.list_resources(mode)

    @classmethod
    def get_model_status(
        cls,
        resource_id,
        dataset_mode,
    ):
        mode = cls._validate_mode(dataset_mode)

        metadata = ModelStore.get_model_metadata(
            resource_id,
            mode,
        )

        if metadata is None:
            return {
                "resourceId": resource_id,
                "datasetMode": mode,
                "status": "MODEL_NOT_AVAILABLE",
                "activeVersion": None,
            }

        return {
            "resourceId": resource_id,
            "datasetMode": mode,
            "status": metadata.get("status", "UNKNOWN"),
            "activeVersion": metadata.get("modelVersion"),
            "trainingTimestamp": metadata.get("trainingTimestamp"),
            "trainingObservations": metadata.get(
                "trainingObservations"
            ),
        }


class EvaluationHistoryService:

    @staticmethod
    def list_history(
        dataset_mode,
        resource_id=None,
        limit=100,
    ):
        try:
            return EvaluationHistoryStore.list_reports(
                dataset_mode=dataset_mode,
                resource_id=resource_id,
                limit=limit,
            )
        except ValueError as exc:
            raise HTTPException(
                status_code=422,
                detail=str(exc),
            )

    @staticmethod
    def get_report(evaluation_id, dataset_mode):
        try:
            report = EvaluationHistoryStore.get_report(
                evaluation_id=evaluation_id,
                dataset_mode=dataset_mode,
            )
        except ValueError as exc:
            raise HTTPException(
                status_code=422,
                detail=str(exc),
            )

        if report is None:
            raise HTTPException(
                status_code=404,
                detail={
                    "status": "EVALUATION_REPORT_NOT_FOUND",
                    "evaluationId": evaluation_id,
                    "datasetMode": dataset_mode,
                },
            )

        return report
