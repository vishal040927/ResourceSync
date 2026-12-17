from datetime import date, datetime
from typing import Optional

from pydantic import BaseModel, Field, ConfigDict


class TrainingObservation(BaseModel):
    model_config = ConfigDict(extra="ignore")

    snapshotId: int
    resourceId: int
    resourceName: str
    resourceCode: str
    departmentCode: str
    snapshotDate: date

    totalQuantity: Optional[float] = None
    availableQuantity: Optional[float] = None
    inUseQuantity: Optional[float] = None
    unavailableQuantity: Optional[float] = None

    availabilityStatus: Optional[str] = None
    dataReliability: Optional[str] = None
    dataSource: Optional[str] = None
    qualityScore: Optional[float] = None
    qualityLevel: Optional[str] = None


class DatasetValidationRequest(BaseModel):
    observations: list[TrainingObservation] = Field(
        default_factory=list
    )


class DatasetValidationResponse(BaseModel):
    totalObservations: int
    uniqueResources: int
    earliestSnapshotDate: Optional[date] = None
    latestSnapshotDate: Optional[date] = None
    observationsWithMissingQuantities: int
    observationsWithInvalidQuantities: int
    resourcesWithHistoricalRecords: int
    resourcesWithInsufficientHistory: int
    readyForTraining: bool
    warnings: list[str]
    validatedAt: datetime


class ResourceFeatureRow(BaseModel):
    snapshotId: int
    resourceId: int
    resourceName: str
    resourceCode: str
    departmentCode: str
    snapshotDate: date

    dayOfWeek: int
    dayOfMonth: int
    month: int

    previousAvailableQuantity: Optional[float] = None
    previousInUseQuantity: Optional[float] = None
    previousTotalQuantity: Optional[float] = None

    sevenDayAvailableQuantity: Optional[float] = None
    sevenDayInUseQuantity: Optional[float] = None

    previousSevenObservationAverageInUse: Optional[float] = None
    previousSevenObservationAverageAvailable: Optional[float] = None

    targetAvailableQuantity: Optional[float] = None
    targetInUseQuantity: Optional[float] = None

    qualityScore: Optional[float] = None
    dataReliability: Optional[str] = None

    trainingEligible: bool
    eligibilityReason: str


class DatasetFeatureResponse(BaseModel):
    totalObservations: int
    generatedFeatureRows: int
    trainingEligibleRows: int
    excludedRows: int
    uniqueResources: int
    duplicateResourceDates: int
    featureRows: list[ResourceFeatureRow]
    warnings: list[str]
    generatedAt: datetime


class ForecastEvaluationRequest(BaseModel):
    datasetMode: str = "GENUINE_HOSPITAL"

    featureRows: list[ResourceFeatureRow] = Field(
        default_factory=list
    )


class ResourceForecastEvaluation(BaseModel):
    resourceId: int
    resourceName: str
    resourceCode: str
    eligibleObservations: int
    trainingObservations: int
    testingObservations: int
    evaluationStatus: str

    availableQuantityMAE: Optional[float] = None
    availableQuantityRMSE: Optional[float] = None
    availableBaselineMAE: Optional[float] = None

    inUseQuantityMAE: Optional[float] = None
    inUseQuantityRMSE: Optional[float] = None
    inUseBaselineMAE: Optional[float] = None

    message: str


class ForecastEvaluationResponse(BaseModel):
    totalFeatureRows: int
    eligibleFeatureRows: int
    evaluatedResources: int
    insufficientHistoryResources: int
    evaluations: list[ResourceForecastEvaluation]
    warnings: list[str]
    evaluatedAt: datetime


class ForecastTrainingRequest(BaseModel):
    datasetMode: str = "GENUINE_HOSPITAL"

    featureRows: list[ResourceFeatureRow] = Field(
        default_factory=list
    )


class ResourceTrainingResult(BaseModel):
    resourceId: int
    resourceName: str
    resourceCode: str
    trainingObservations: int
    trainingStatus: str
    modelSaved: bool
    modelVersion: Optional[str] = None
    datasetMode: Optional[str] = None
    message: str


class ForecastTrainingResponse(BaseModel):
    datasetMode: str
    totalFeatureRows: int
    eligibleFeatureRows: int
    trainedResources: int
    skippedResources: int
    results: list[ResourceTrainingResult]
    trainedAt: datetime


class ForecastPredictionRequest(BaseModel):
    datasetMode: str = "GENUINE_HOSPITAL"
    featureRow: ResourceFeatureRow


class ForecastPredictionResponse(BaseModel):
    resourceId: int
    resourceName: str
    resourceCode: str
    datasetMode: str
    modelVersion: str
    lastObservedDate: date
    forecastDate: date
    predictedAvailableQuantity: float
    predictedInUseQuantity: float
    assumedTotalQuantity: Optional[float] = None
    modelType: str
    predictionStatus: str
    warning: Optional[str] = None
    generatedAt: datetime


class ForecastHorizonRequest(BaseModel):
    datasetMode: str = "GENUINE_HOSPITAL"
    featureRow: ResourceFeatureRow

    forecastDays: int = Field(
        default=7,
        ge=1,
        le=10,
    )

    safetyThresholdPercentage: float = Field(
        default=20.0,
        ge=0.0,
        le=100.0,
    )


class ResourceDailyForecast(BaseModel):
    forecastDate: date
    predictedAvailableQuantity: float
    predictedInUseQuantity: float
    predictedUnavailableQuantity: float
    assumedTotalQuantity: float
    availabilityPercentage: float
    riskLevel: str


class ForecastHorizonResponse(BaseModel):
    resourceId: int
    resourceName: str
    resourceCode: str
    datasetMode: str
    modelVersion: str

    lastObservedDate: date

    # Actual quantities from the latest observation.
    lastObservedAvailableQuantity: float
    lastObservedTotalQuantity: float

    forecastStartDate: date
    forecastEndDate: date

    forecastDays: int
    safetyThresholdPercentage: float

    minimumPredictedAvailableQuantity: float
    minimumAvailabilityDate: date

    firstSafetyThresholdBreachDate: Optional[date] = None
    estimatedExhaustionDate: Optional[date] = None

    demandTrend: str
    dailyForecasts: list[ResourceDailyForecast]

    modelType: str
    predictionStatus: str

    warnings: list[str]
    generatedAt: datetime


class ModelMetadataResponse(BaseModel):
    resourceId: int
    datasetMode: str
    modelVersion: str
    trainingTimestamp: str
    trainingObservations: int
    modelType: str
    featureColumns: list[str]
    metrics: Optional[dict] = None
    status: str


class ModelVersionListResponse(BaseModel):
    resourceId: int
    datasetMode: str
    activeVersion: Optional[str] = None
    versions: list[dict]