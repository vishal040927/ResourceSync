import hmac
import os
from datetime import datetime, timezone
from typing import Any

from fastapi import Depends, FastAPI, Header, HTTPException, status

SERVICE_NAME = "ResourceSync ML Service"
SERVICE_VERSION = "0.2.0"
SERVICE_TOKEN_ENV = "RESOURCESYNC_ML_SERVICE_TOKEN"

app = FastAPI(
    title=SERVICE_NAME,
    version=SERVICE_VERSION,
    description=(
        "ResourceSync hospital resource forecasting and "
        "decision-support ML service."
    ),
    docs_url=None,
    redoc_url=None,
)


def require_service_token(
    supplied_token: str | None = Header(
        default=None,
        alias="X-ResourceSync-Service-Token",
    ),
) -> None:
    expected_token = os.getenv(SERVICE_TOKEN_ENV)

    if not expected_token or not expected_token.strip():
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="ML service authentication is not configured.",
        )

    if supplied_token is None or not hmac.compare_digest(
        supplied_token,
        expected_token,
    ):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or missing ML service token.",
        )


def operation_not_enabled(operation: str) -> None:
    raise HTTPException(
        status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
        detail={
            "code": "ML_OPERATION_NOT_ENABLED",
            "operation": operation,
            "message": (
                "This operation is not enabled. No model prediction, "
                "training result, or shortage assessment was generated."
            ),
        },
    )


@app.get("/")
def service_information() -> dict[str, Any]:
    return {
        "service": SERVICE_NAME,
        "version": SERVICE_VERSION,
        "status": "RUNNING",
        "capabilities": {
            "health_check": "AVAILABLE",
            "authenticated_api_contracts": "AVAILABLE",
            "operational_forecasting": "NOT_ENABLED",
            "model_inference": "NOT_ENABLED",
            "model_training": "NOT_ENABLED",
            "shortage_assessment": "NOT_ENABLED",

            "automatic_retraining": "DISABLED",
        },
        "data_policy": {
            "genuine_hospital_data": (
                "Operational observations only; not foundation "
                "model training data."
            ),
            "public_research_datasets": (
                "Research and validation only until approved "
                "for a specific operational use."
            ),
        },
    }


@app.get("/health")
def health_check() -> dict[str, str]:
    return {
        "status": "UP",
        "service": SERVICE_NAME,
        "version": SERVICE_VERSION,
        "checkedAt": datetime.now(timezone.utc).isoformat(),
    }


@app.post("/api/v1/ml/dataset/features")
def generate_dataset_features(
    payload: dict[str, Any],
    _: None = Depends(require_service_token),
) -> None:
    operation_not_enabled("dataset_features")


@app.post("/api/v1/ml/forecast/evaluate")
def evaluate_forecast(
    payload: dict[str, Any],
    _: None = Depends(require_service_token),
) -> None:
    operation_not_enabled("forecast_evaluation")


@app.post("/api/v1/ml/forecast/train")
def train_forecast(
    payload: dict[str, Any],
    _: None = Depends(require_service_token),
) -> None:
    operation_not_enabled("forecast_training")


@app.post("/api/v1/ml/forecast/predict")
def predict_forecast(
    payload: dict[str, Any],
    _: None = Depends(require_service_token),
) -> None:
    operation_not_enabled("single_forecast")


@app.post("/api/v1/ml/forecast/predict/horizon")
def predict_forecast_horizon(
    payload: dict[str, Any],
    _: None = Depends(require_service_token),
) -> None:
    operation_not_enabled("horizon_forecast")


@app.post("/api/v1/ml/forecast/predict/batch")
def predict_forecast_batch(
    payload: list[dict[str, Any]],
    _: None = Depends(require_service_token),
) -> None:
    operation_not_enabled("batch_forecast")


@app.post("/api/v1/ml/shortage/assess")
def assess_shortage(
    payload: dict[str, Any],
    _: None = Depends(require_service_token),
) -> None:
    operation_not_enabled("shortage_assessment")
