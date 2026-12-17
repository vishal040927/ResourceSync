
import json
import uuid

from pathlib import Path
from datetime import datetime, timezone

from app.model_store import ModelStore


class EvaluationHistoryStore:

    HISTORY_DIRECTORY = (
        ModelStore.MODEL_DIRECTORY / "evaluations"
    )

    @classmethod
    def _get_mode_directory(cls, dataset_mode):
        mode = ModelStore.validate_dataset_mode(dataset_mode)

        directory = cls.HISTORY_DIRECTORY / mode
        directory.mkdir(parents=True, exist_ok=True)

        return directory

    @staticmethod
    def _write_json_atomically(path, data):
        path.parent.mkdir(parents=True, exist_ok=True)

        temporary_path = path.with_name(
            f"{path.name}.{uuid.uuid4().hex}.tmp"
        )

        try:
            with temporary_path.open("w", encoding="utf-8") as file:
                json.dump(
                    data,
                    file,
                    indent=4,
                    ensure_ascii=False,
                    default=str,
                )
                file.flush()

            temporary_path.replace(path)

        finally:
            if temporary_path.exists():
                temporary_path.unlink()

    @classmethod
    def save_report(cls, report):
        mode = ModelStore.validate_dataset_mode(
            report["datasetMode"]
        )

        evaluation_id = str(uuid.uuid4())
        report["evaluationId"] = evaluation_id
        report["datasetMode"] = mode
        report["storedAt"] = datetime.now(
            timezone.utc
        ).isoformat()

        directory = cls._get_mode_directory(mode)
        report_path = directory / f"{evaluation_id}.json"

        cls._write_json_atomically(report_path, report)

        return report

    @classmethod
    def get_report(cls, evaluation_id, dataset_mode):
        mode = ModelStore.validate_dataset_mode(dataset_mode)

        try:
            safe_id = str(uuid.UUID(str(evaluation_id)))
        except ValueError:
            return None

        report_path = (
            cls._get_mode_directory(mode) / f"{safe_id}.json"
        )

        if not report_path.exists():
            return None

        with report_path.open("r", encoding="utf-8") as file:
            return json.load(file)

    @classmethod
    def list_reports(
        cls,
        dataset_mode,
        resource_id=None,
        limit=100,
    ):
        mode = ModelStore.validate_dataset_mode(dataset_mode)

        if limit < 1 or limit > 1000:
            raise ValueError("Limit must be between 1 and 1000.")

        directory = cls._get_mode_directory(mode)

        reports = []

        for report_path in directory.glob("*.json"):
            try:
                with report_path.open(
                    "r",
                    encoding="utf-8",
                ) as file:
                    report = json.load(file)

                if report.get("datasetMode") != mode:
                    continue

                evaluations = report.get("evaluations", [])

                if resource_id is not None:
                    evaluations = [
                        item for item in evaluations
                        if item.get("resourceId") == resource_id
                    ]

                    if not evaluations:
                        continue

                reports.append({
                    "evaluationId": report.get("evaluationId"),
                    "datasetMode": mode,
                    "evaluatedAt": report.get("evaluatedAt"),
                    "storedAt": report.get("storedAt"),
                    "evaluationMethod": report.get(
                        "evaluationMethod"
                    ),
                    "totalFeatureRows": report.get(
                        "totalFeatureRows"
                    ),
                    "eligibleFeatureRows": report.get(
                        "eligibleFeatureRows"
                    ),
                    "evaluatedResources": report.get(
                        "evaluatedResources"
                    ),
                    "insufficientHistoryResources": report.get(
                        "insufficientHistoryResources"
                    ),
                    "metricsAttachedResources": report.get(
                        "metricsAttachedResources"
                    ),
                    "metricsSkippedResources": report.get(
                        "metricsSkippedResources"
                    ),
                    "resourceEvaluations": evaluations,
                })

            except (OSError, json.JSONDecodeError):
                continue

        reports.sort(
            key=lambda item: item.get("storedAt") or "",
            reverse=True,
        )

        return reports[:limit]
