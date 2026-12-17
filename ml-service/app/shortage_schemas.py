
from datetime import datetime, timezone
from typing import Optional

from pydantic import BaseModel, Field

from app.schemas import (
    ForecastPredictionResponse,
    ForecastHorizonResponse,
)


class ShortageAssessmentRequest(BaseModel):
    predictions: list[ForecastPredictionResponse] = Field(
        default_factory=list
    )

    horizonForecasts: list[ForecastHorizonResponse] = Field(
        default_factory=list
    )


class ResourceShortageAssessment(BaseModel):
    resourceId: int
    resourceName: str
    resourceCode: str

    forecastDate: Optional[datetime] = None

    predictedAvailableQuantity: float
    predictedInUseQuantity: float
    assumedTotalQuantity: Optional[float] = None

    availabilityPercentage: Optional[float] = None
    riskScore: Optional[float] = None

    riskLevel: str
    riskReason: str
    recommendedAttention: str

    # Crisis prevention
    crisisPreventionWindowDays: Optional[int] = None

    firstSafetyThresholdBreachDate: Optional[datetime] = None
    estimatedExhaustionDate: Optional[datetime] = None

    safetyThresholdPercentage: Optional[float] = None

    # Minimum intervention
    minimumInterventionQuantity: Optional[float] = None
    interventionRequired: bool = False
    interventionCalculationStatus: str = "NOT_CALCULATED"

    # Recovery window
    recoveryWindowDays: Optional[int] = None
    estimatedRecoveryDate: Optional[datetime] = None
    recoveryStatus: str = "NOT_CALCULATED"

    minimumPredictedAvailableQuantity: Optional[float] = None
    minimumAvailabilityDate: Optional[datetime] = None

    demandTrend: Optional[str] = None
    modelVersion: Optional[str] = None
    forecastDays: Optional[int] = None

    forecastWarnings: list[str] = Field(
        default_factory=list
    )


class ShortageAssessmentResponse(BaseModel):
    totalResourcesAssessed: int

    normalRiskResources: int
    mediumRiskResources: int
    highRiskResources: int
    criticalRiskResources: int
    insufficientDataResources: int

    assessments: list[ResourceShortageAssessment] = Field(
        default_factory=list
    )

    thresholdDescription: list[str] = Field(
        default_factory=list
    )

    assessmentMethod: str

    assessedAt: datetime = Field(
        default_factory=lambda: datetime.now(timezone.utc)
    )
