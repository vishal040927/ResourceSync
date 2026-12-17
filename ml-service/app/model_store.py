
import json
import uuid
import joblib

from pathlib import Path
from datetime import datetime, timezone


class ModelStore:

    MODEL_DIRECTORY = (
        Path(__file__).resolve().parent.parent / "models"
    )

    VALID_DATASET_MODES = {
        "SYNTHETIC_EXPERIMENT",
        "GENUINE_HOSPITAL",
    }

    @classmethod
    def ensure_directory(cls):
        cls.MODEL_DIRECTORY.mkdir(
            parents=True,
            exist_ok=True,
        )

    @classmethod
    def validate_dataset_mode(cls, dataset_mode):
        mode = str(dataset_mode).upper()

        if mode not in cls.VALID_DATASET_MODES:
            raise ValueError(
                f"Invalid dataset mode: {dataset_mode}"
            )

        return mode

    @classmethod
    def generate_version(cls):
        timestamp = datetime.now(timezone.utc).strftime(
            "%Y%m%dT%H%M%SZ"
        )

        return f"v_{timestamp}_{uuid.uuid4().hex[:8]}"

    @classmethod
    def get_resource_directory(
        cls,
        resource_id,
        dataset_mode,
    ):
        mode = cls.validate_dataset_mode(dataset_mode)

        return (
            cls.MODEL_DIRECTORY
            / mode
            / f"resource_{resource_id}"
        )

    @classmethod
    def get_version_directory(
        cls,
        resource_id,
        dataset_mode,
        version,
    ):
        return (
            cls.get_resource_directory(
                resource_id,
                dataset_mode,
            )
            / version
        )

    @classmethod
    def save_model(
        cls,
        resource_id,
        target,
        model,
        dataset_mode,
        version,
    ):
        cls.ensure_directory()

        mode = cls.validate_dataset_mode(dataset_mode)

        if target not in {"available", "in_use"}:
            raise ValueError("Invalid model target.")

        directory = cls.get_version_directory(
            resource_id,
            mode,
            version,
        )

        directory.mkdir(
            parents=True,
            exist_ok=True,
        )

        model_path = directory / f"{target}.joblib"

        joblib.dump(model, model_path)

        return str(model_path)

    @classmethod
    def register_version(
        cls,
        resource_id,
        dataset_mode,
        version,
        metadata,
    ):
        mode = cls.validate_dataset_mode(dataset_mode)

        directory = cls.get_version_directory(
            resource_id,
            mode,
            version,
        )

        available_path = directory / "available.joblib"
        in_use_path = directory / "in_use.joblib"

        if not available_path.exists() or not in_use_path.exists():
            raise FileNotFoundError(
                "Both model files must exist before registration."
            )

        complete_metadata = {
            **metadata,
            "resourceId": resource_id,
            "datasetMode": mode,
            "modelVersion": version,
            "registeredAt": datetime.now(
                timezone.utc
            ).isoformat(),
        }

        metadata_path = directory / "metadata.json"

        cls._write_json_atomically(
            metadata_path,
            complete_metadata,
        )

        active_path = (
            cls.get_resource_directory(resource_id, mode)
            / "active.json"
        )

        cls._write_json_atomically(
            active_path,
            {
                "resourceId": resource_id,
                "datasetMode": mode,
                "activeVersion": version,
                "updatedAt": datetime.now(
                    timezone.utc
                ).isoformat(),
            },
        )

        return complete_metadata

    @staticmethod
    def _write_json_atomically(path, data):
        path.parent.mkdir(
            parents=True,
            exist_ok=True,
        )

        temporary_path = path.with_name(
            f"{path.name}.{uuid.uuid4().hex}.tmp"
        )

        try:
            with temporary_path.open(
                "w",
                encoding="utf-8",
            ) as file:
                json.dump(
                    data,
                    file,
                    indent=4,
                    default=str,
                )
                file.flush()

            temporary_path.replace(path)

        finally:
            if temporary_path.exists():
                temporary_path.unlink()

    @classmethod
    def attach_evaluation_metrics(
        cls,
        resource_id,
        dataset_mode,
        expected_training_observations,
        expected_first_training_date,
        expected_last_training_date,
        metrics,
    ):
        """
        Attach chronological validation metrics only when the
        active model metadata matches the evaluated training data.
        """

        mode = cls.validate_dataset_mode(dataset_mode)

        active_version = cls.get_active_version(
            resource_id,
            mode,
        )

        if not active_version:
            return {
                "attached": False,
                "reason": "NO_ACTIVE_MODEL",
            }

        directory = cls.get_version_directory(
            resource_id,
            mode,
            active_version,
        )

        metadata_path = directory / "metadata.json"

        if not metadata_path.exists():
            return {
                "attached": False,
                "reason": "MODEL_METADATA_NOT_FOUND",
            }

        with metadata_path.open(
            "r",
            encoding="utf-8",
        ) as file:
            metadata = json.load(file)

        if metadata.get("resourceId") != resource_id:
            return {
                "attached": False,
                "reason": "RESOURCE_MISMATCH",
            }

        if metadata.get("datasetMode") != mode:
            return {
                "attached": False,
                "reason": "DATASET_MODE_MISMATCH",
            }

        if metadata.get("modelVersion") != active_version:
            return {
                "attached": False,
                "reason": "MODEL_VERSION_MISMATCH",
            }

        if (
            metadata.get("trainingObservations")
            != expected_training_observations
        ):
            return {
                "attached": False,
                "reason": "TRAINING_COUNT_MISMATCH",
            }

        if (
            metadata.get("firstTrainingDate")
            != expected_first_training_date
        ):
            return {
                "attached": False,
                "reason": "FIRST_TRAINING_DATE_MISMATCH",
            }

        if (
            metadata.get("lastTrainingDate")
            != expected_last_training_date
        ):
            return {
                "attached": False,
                "reason": "LAST_TRAINING_DATE_MISMATCH",
            }

        evaluation_metrics = {
            **metrics,
            "evaluationMethod": "CHRONOLOGICAL_HOLDOUT",
            "evaluationTimestamp": datetime.now(
                timezone.utc
            ).isoformat(),
            "evaluatedModelVersion": active_version,
            "datasetMode": mode,
        }

        metadata["metrics"] = evaluation_metrics
        metadata["evaluationStatus"] = "EVALUATED"
        metadata["notes"] = (
            "Chronological validation metrics are attached. "
            "These are one-step-ahead holdout results and do not "
            "establish multi-day forecast accuracy."
        )

        cls._write_json_atomically(
            metadata_path,
            metadata,
        )

        return {
            "attached": True,
            "modelVersion": active_version,
            "datasetMode": mode,
        }

    @classmethod
    def get_active_version(
        cls,
        resource_id,
        dataset_mode,
    ):
        mode = cls.validate_dataset_mode(dataset_mode)

        active_path = (
            cls.get_resource_directory(resource_id, mode)
            / "active.json"
        )

        if not active_path.exists():
            return None

        with active_path.open(
            "r",
            encoding="utf-8",
        ) as file:
            return json.load(file).get("activeVersion")

    @classmethod
    def load_model(
        cls,
        resource_id,
        target,
        dataset_mode,
        version=None,
    ):
        mode = cls.validate_dataset_mode(dataset_mode)

        if target not in {"available", "in_use"}:
            raise ValueError("Invalid model target.")

        if version is None:
            version = cls.get_active_version(
                resource_id,
                mode,
            )

        if not version:
            return None

        directory = cls.get_version_directory(
            resource_id,
            mode,
            version,
        )

        metadata_path = directory / "metadata.json"
        model_path = directory / f"{target}.joblib"

        if not metadata_path.exists() or not model_path.exists():
            return None

        with metadata_path.open(
            "r",
            encoding="utf-8",
        ) as file:
            metadata = json.load(file)

        if metadata.get("datasetMode") != mode:
            return None

        if metadata.get("resourceId") != resource_id:
            return None

        if metadata.get("modelVersion") != version:
            return None

        return joblib.load(model_path)

    @classmethod
    def model_exists(
        cls,
        resource_id,
        target,
        dataset_mode,
    ):
        return (
            cls.load_model(
                resource_id,
                target,
                dataset_mode,
            )
            is not None
        )

    @classmethod
    def get_model_metadata(
        cls,
        resource_id,
        dataset_mode,
        version=None,
    ):
        mode = cls.validate_dataset_mode(dataset_mode)

        if version is None:
            version = cls.get_active_version(
                resource_id,
                mode,
            )

        if not version:
            return None

        directory = cls.get_version_directory(
            resource_id,
            mode,
            version,
        )

        metadata_path = directory / "metadata.json"

        if not metadata_path.exists():
            return None

        with metadata_path.open(
            "r",
            encoding="utf-8",
        ) as file:
            return json.load(file)

    @classmethod
    def list_model_versions(
        cls,
        resource_id,
        dataset_mode,
    ):
        mode = cls.validate_dataset_mode(dataset_mode)

        directory = cls.get_resource_directory(
            resource_id,
            mode,
        )

        if not directory.exists():
            return []

        versions = []

        for version_directory in sorted(directory.iterdir()):
            if not version_directory.is_dir():
                continue

            metadata_path = (
                version_directory / "metadata.json"
            )

            if not metadata_path.exists():
                continue

            with metadata_path.open(
                "r",
                encoding="utf-8",
            ) as file:
                versions.append(json.load(file))

        return versions

    @classmethod
    def list_resources(cls, dataset_mode):
        mode = cls.validate_dataset_mode(dataset_mode)

        mode_directory = cls.MODEL_DIRECTORY / mode

        if not mode_directory.exists():
            return []

        resources = []

        for resource_directory in mode_directory.iterdir():
            if not resource_directory.is_dir():
                continue

            try:
                resource_id = int(
                    resource_directory.name.replace(
                        "resource_",
                        "",
                    )
                )
            except ValueError:
                continue

            metadata = cls.get_model_metadata(
                resource_id,
                mode,
            )

            if metadata:
                resources.append(metadata)

        return resources
