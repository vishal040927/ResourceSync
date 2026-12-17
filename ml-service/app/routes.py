
from fastapi import APIRouter, Query

from app.schemas import (
    DatasetValidationRequest,
    DatasetValidationResponse,
    DatasetFeatureResponse,
    ForecastEvaluationRequest,
    ForecastEvaluationResponse,
    ForecastTrainingRequest,
    ForecastTrainingResponse,
    ForecastPredictionRequest,
    ForecastPredictionResponse,
    ForecastHorizonRequest,
    ForecastHorizonResponse,
    ModelVersionListResponse,
)

from app.shortage_schemas import (
    ShortageAssessmentRequest,
    ShortageAssessmentResponse,
)

from app.services import (
    DatasetValidationService,
    DatasetFeatureService,
    ForecastEvaluationService,
    ForecastTrainingService,
    ForecastPredictionService,
    ForecastHorizonService,
    ForecastBatchPredictionService,
    ModelManagementService,
    EvaluationHistoryService,
)

from app.shortage_detection import ShortageDetectionService


router = APIRouter(
    prefix="/api/v1/ml",
    tags=["Machine Learning"],
)


@router.post(
    "/dataset/validate",
    response_model=DatasetValidationResponse,
)
def validate_dataset(request: DatasetValidationRequest):
    return DatasetValidationService.validate(request)


@router.post(
    "/dataset/features",
    response_model=DatasetFeatureResponse,
)
def generate_dataset_features(request: DatasetValidationRequest):
    return DatasetFeatureService.generate(request)


@router.post(
    "/forecast/evaluate",
    response_model=ForecastEvaluationResponse,
)
def evaluate_forecast(request: ForecastEvaluationRequest):
    return ForecastEvaluationService.evaluate(request)


# ---------------- EVALUATION HISTORY ----------------


@router.get("/forecast/evaluations/history")
def list_evaluation_history(
    datasetMode: str = Query(default="GENUINE_HOSPITAL"),
    resourceId: int | None = Query(default=None, ge=1),
    limit: int = Query(default=100, ge=1, le=1000),
):
    return EvaluationHistoryService.list_history(
        dataset_mode=datasetMode,
        resource_id=resourceId,
        limit=limit,
    )


@router.get("/forecast/evaluations/history/{evaluation_id}")
def get_evaluation_history_report(
    evaluation_id: str,
    datasetMode: str = Query(default="GENUINE_HOSPITAL"),
):
    return EvaluationHistoryService.get_report(
        evaluation_id=evaluation_id,
        dataset_mode=datasetMode,
    )


@router.post(
    "/forecast/train",
    response_model=ForecastTrainingResponse,
)
def train_forecast_models(request: ForecastTrainingRequest):
    return ForecastTrainingService.train(request)


@router.post(
    "/forecast/predict",
    response_model=ForecastPredictionResponse,
)
def predict_resource_forecast(request: ForecastPredictionRequest):
    return ForecastPredictionService.predict(request)


@router.post(
    "/forecast/predict/horizon",
    response_model=ForecastHorizonResponse,
)
def predict_resource_forecast_horizon(
    request: ForecastHorizonRequest,
):
    return ForecastHorizonService.predict(request)


@router.post(
    "/forecast/predict/batch",
    response_model=list[ForecastPredictionResponse],
)
def predict_resource_forecasts_batch(
    requests: list[ForecastPredictionRequest],
):
    return ForecastBatchPredictionService.predict(requests)


# ---------------- MODEL MANAGEMENT ----------------


@router.get("/models")
def list_models(
    datasetMode: str = Query(default="GENUINE_HOSPITAL"),
):
    return ModelManagementService.list_models(datasetMode)


@router.get("/models/{resource_id}")
def get_resource_model(
    resource_id: int,
    datasetMode: str = Query(default="GENUINE_HOSPITAL"),
):
    return ModelManagementService.get_resource_model(
        resource_id,
        datasetMode,
    )


@router.get(
    "/models/{resource_id}/versions",
    response_model=ModelVersionListResponse,
)
def get_resource_model_versions(
    resource_id: int,
    datasetMode: str = Query(default="GENUINE_HOSPITAL"),
):
    return ModelManagementService.get_resource_versions(
        resource_id,
        datasetMode,
    )


@router.get("/models/{resource_id}/status")
def get_resource_model_status(
    resource_id: int,
    datasetMode: str = Query(default="GENUINE_HOSPITAL"),
):
    return ModelManagementService.get_model_status(
        resource_id,
        datasetMode,
    )


# ---------------- SHORTAGE ASSESSMENT ----------------


@router.post(
    "/shortage/assess",
    response_model=ShortageAssessmentResponse,
)
def assess_resource_shortages(
    request: ShortageAssessmentRequest,
):
    return ShortageDetectionService.assess(request)
