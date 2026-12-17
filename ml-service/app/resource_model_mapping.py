
from fastapi import HTTPException

from app.model_store import ModelStore


class ResourceModelMappingService:

    MODEL_TRAINING_MODE = "SYNTHETIC_EXPERIMENT"

    @staticmethod
    def normalize_code(resource_code):
        if resource_code is None:
            return ""

        return str(resource_code).strip().upper()

    @classmethod
    def resolve_model_resource(cls, resource_code):
        """
        Resolve a genuine hospital resource to its compatible
        synthetic-trained model using an exact resource-code match.

        The genuine resource ID is never replaced in prediction output.
        Only the internal model lookup uses the synthetic resource ID.
        """

        genuine_code = cls.normalize_code(resource_code)

        if not genuine_code:
            raise HTTPException(
                status_code=422,
                detail={
                    "status": "RESOURCE_MODEL_MAPPING_FAILED",
                    "message": (
                        "A genuine resource code is required "
                        "for synthetic model mapping."
                    ),
                },
            )

        synthetic_models = ModelStore.list_resources(
            cls.MODEL_TRAINING_MODE
        )

        matches = [
            metadata
            for metadata in synthetic_models
            if cls.normalize_code(
                metadata.get("resourceCode")
            ) == genuine_code
            and metadata.get("status") == "ACTIVE"
        ]

        if not matches:
            raise HTTPException(
                status_code=404,
                detail={
                    "status": "MODEL_MAPPING_NOT_FOUND",
                    "genuineResourceCode": genuine_code,
                    "modelTrainingMode": cls.MODEL_TRAINING_MODE,
                    "message": (
                        "No active synthetic-trained model "
                        "matches this genuine resource code."
                    ),
                },
            )

        if len(matches) > 1:
            raise HTTPException(
                status_code=409,
                detail={
                    "status": "AMBIGUOUS_MODEL_MAPPING",
                    "genuineResourceCode": genuine_code,
                    "matchingModelResourceIds": [
                        item.get("resourceId")
                        for item in matches
                    ],
                    "message": (
                        "Multiple synthetic models match this "
                        "resource code. An explicit mapping is required."
                    ),
                },
            )

        metadata = matches[0]
        synthetic_resource_id = metadata.get("resourceId")

        if synthetic_resource_id is None:
            raise HTTPException(
                status_code=500,
                detail="Synthetic model metadata has no resource ID.",
            )

        active_version = ModelStore.get_active_version(
            synthetic_resource_id,
            cls.MODEL_TRAINING_MODE,
        )

        if not active_version:
            raise HTTPException(
                status_code=404,
                detail={
                    "status": "MODEL_NOT_AVAILABLE",
                    "syntheticResourceId": synthetic_resource_id,
                    "message": "The matching model has no active version.",
                },
            )

        available_model = ModelStore.load_model(
            synthetic_resource_id,
            "available",
            cls.MODEL_TRAINING_MODE,
            active_version,
        )

        in_use_model = ModelStore.load_model(
            synthetic_resource_id,
            "in_use",
            cls.MODEL_TRAINING_MODE,
            active_version,
        )

        if available_model is None or in_use_model is None:
            raise HTTPException(
                status_code=404,
                detail={
                    "status": "MODEL_FILES_NOT_AVAILABLE",
                    "syntheticResourceId": synthetic_resource_id,
                    "modelVersion": active_version,
                },
            )

        return {
            "genuineResourceCode": genuine_code,
            "syntheticResourceId": synthetic_resource_id,
            "syntheticResourceName": metadata.get("resourceName"),
            "syntheticResourceCode": metadata.get("resourceCode"),
            "modelTrainingMode": cls.MODEL_TRAINING_MODE,
            "modelVersion": active_version,
            "status": "MAPPED",
        }
