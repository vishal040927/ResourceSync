
import pytest
from fastapi.testclient import TestClient

from app.main import app


TEST_TOKEN = "resourcesync-test-token-only"


POST_CASES = [
    ("/api/v1/ml/dataset/features", {"observations": []}),
    ("/api/v1/ml/forecast/evaluate", {
        "datasetMode": "GENUINE_HOSPITAL",
        "featureRows": [],
    }),
    ("/api/v1/ml/forecast/train", {
        "datasetMode": "GENUINE_HOSPITAL",
        "featureRows": [],
    }),
    ("/api/v1/ml/forecast/predict", {
        "datasetMode": "GENUINE_HOSPITAL",
        "featureRow": {},
    }),
    ("/api/v1/ml/forecast/predict/horizon", {
        "datasetMode": "GENUINE_HOSPITAL",
        "featureRow": {},
        "forecastDays": 7,
        "safetyThresholdPercentage": 20,
    }),
    ("/api/v1/ml/forecast/predict/batch", []),
    ("/api/v1/ml/shortage/assess", {"horizonForecasts": []}),
]


@pytest.fixture
def client():
    return TestClient(app)


def test_health_endpoint_is_public(client):
    response = client.get("/health")

    assert response.status_code == 200
    assert response.json()["status"] == "UP"
    assert response.json()["service"] == "ResourceSync ML Service"


def test_service_information_is_public(client):
    response = client.get("/")

    assert response.status_code == 200

    data = response.json()
    capabilities = data["capabilities"]

    assert data["status"] == "RUNNING"
    assert capabilities["health_check"] == "AVAILABLE"
    assert capabilities["authenticated_api_contracts"] == "AVAILABLE"

    assert capabilities["operational_forecasting"] == "NOT_ENABLED"
    assert capabilities["model_inference"] == "NOT_ENABLED"
    assert capabilities["model_training"] == "NOT_ENABLED"
    assert capabilities["shortage_assessment"] == "NOT_ENABLED"
    assert capabilities["automatic_retraining"] == "DISABLED"

    assert "synthetic_training" not in capabilities

    assert "not foundation model training data" in (
        data["data_policy"]["genuine_hospital_data"]
    )


def test_missing_server_token_configuration_returns_503(
    client,
    monkeypatch,
):
    monkeypatch.delenv("RESOURCESYNC_ML_SERVICE_TOKEN", raising=False)

    response = client.post(
        "/api/v1/ml/forecast/predict",
        json={"datasetMode": "GENUINE_HOSPITAL", "featureRow": {}},
    )

    assert response.status_code == 503
    assert response.json()["detail"] == (
        "ML service authentication is not configured."
    )


@pytest.mark.parametrize(
    ("path", "payload"),
    POST_CASES,
)
def test_missing_request_token_returns_401(
    client,
    monkeypatch,
    path,
    payload,
):
    monkeypatch.setenv("RESOURCESYNC_ML_SERVICE_TOKEN", TEST_TOKEN)

    response = client.post(path, json=payload)

    assert response.status_code == 401
    assert response.json()["detail"] == "Invalid or missing ML service token."


@pytest.mark.parametrize(
    ("path", "payload"),
    POST_CASES,
)
def test_invalid_request_token_returns_401(
    client,
    monkeypatch,
    path,
    payload,
):
    monkeypatch.setenv("RESOURCESYNC_ML_SERVICE_TOKEN", TEST_TOKEN)

    response = client.post(
        path,
        json=payload,
        headers={"X-ResourceSync-Service-Token": "incorrect-test-token"},
    )

    assert response.status_code == 401
    assert response.json()["detail"] == "Invalid or missing ML service token."


@pytest.mark.parametrize(
    ("path", "payload"),
    POST_CASES,
)
def test_valid_token_reaches_disabled_operation_response(
    client,
    monkeypatch,
    path,
    payload,
):
    monkeypatch.setenv("RESOURCESYNC_ML_SERVICE_TOKEN", TEST_TOKEN)

    response = client.post(
        path,
        json=payload,
        headers={"X-ResourceSync-Service-Token": TEST_TOKEN},
    )

    assert response.status_code == 503

    detail = response.json()["detail"]
    assert detail["code"] == "ML_OPERATION_NOT_ENABLED"
    assert "No model prediction" in detail["message"]


def test_batch_endpoint_rejects_object_instead_of_array(
    client,
    monkeypatch,
):
    monkeypatch.setenv("RESOURCESYNC_ML_SERVICE_TOKEN", TEST_TOKEN)

    response = client.post(
        "/api/v1/ml/forecast/predict/batch",
        json={"observations": []},
        headers={"X-ResourceSync-Service-Token": TEST_TOKEN},
    )

    assert response.status_code == 422
