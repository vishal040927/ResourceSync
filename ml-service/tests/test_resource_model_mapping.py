
from fastapi import HTTPException

from app.resource_model_mapping import ResourceModelMappingService


def test_icu_bed_model_mapping():

    resource_code = "ICU-BED-001"

    print("\nTesting Resource Model Mapping...")
    print(f"Genuine Resource Code: {resource_code}")

    try:
        result = (
            ResourceModelMappingService.resolve_model_resource(
                resource_code
            )
        )

        print("\nMapping Result:")
        print("-----------------------------------")
        print(f"Status: {result['status']}")
        print(
            f"Genuine Resource Code: "
            f"{result['genuineResourceCode']}"
        )
        print(
            f"Synthetic Resource ID: "
            f"{result['syntheticResourceId']}"
        )
        print(
            f"Synthetic Resource Name: "
            f"{result['syntheticResourceName']}"
        )
        print(
            f"Model Training Mode: "
            f"{result['modelTrainingMode']}"
        )
        print(
            f"Model Version: "
            f"{result['modelVersion']}"
        )
        print("-----------------------------------")

        assert result["status"] == "MAPPED"
        assert result["genuineResourceCode"] == resource_code
        assert result["syntheticResourceCode"] == resource_code
        assert result["syntheticResourceId"] is not None
        assert result["modelTrainingMode"] == "SYNTHETIC_EXPERIMENT"
        assert result["modelVersion"] is not None

        print("\nSUCCESS: ICU-BED-001 mapping verified.")

        return result

    except HTTPException as exc:
        print("\nMAPPING FAILED")
        print(f"HTTP Status: {exc.status_code}")
        print(f"Details: {exc.detail}")
        raise


if __name__ == "__main__":
    test_icu_bed_model_mapping()
