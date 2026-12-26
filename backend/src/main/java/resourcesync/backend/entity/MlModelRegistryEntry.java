package resourcesync.backend.entity;

import resourcesync.backend.enums.AssetClass;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

import java.time.LocalDateTime;

@Entity
@Immutable
@Table(name = "ml_model_registry")
public class MlModelRegistryEntry {

    @Id
    @Column(name = "model_id", length = 100)
    private String modelId;

    @Column(name = "model_version", nullable = false, length = 40)
    private String modelVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "asset_class", nullable = false, length = 20)
    private AssetClass assetClass;

    @Column(name = "research_category_code", length = 40)
    private String researchCategoryCode;

    @Column(name = "target_metric", nullable = false, length = 60)
    private String targetMetric;

    @Column(name = "artifact_file_name", nullable = false, length = 255)
    private String artifactFileName;

    @Column(name = "artifact_sha256", nullable = false, length = 64)
    private String artifactSha256;

    @Column(name = "feature_contract_version", nullable = false, length = 60)
    private String featureContractVersion;

    @Column(name = "training_dataset_provenance", nullable = false, length = 500)
    private String trainingDatasetProvenance;

    @Column(name = "evaluation_report_path", nullable = false, length = 500)
    private String evaluationReportPath;

    @Column(name = "unseen_hospital_compatible", nullable = false)
    private Boolean unseenHospitalCompatible;

    @Column(name = "approved_for_operational_use", nullable = false)
    private Boolean approvedForOperationalUse;

    @Column(name = "frozen", nullable = false)
    private Boolean frozen;

    @Column(name = "registered_at", nullable = false)
    private LocalDateTime registeredAt;

    public String getModelId() { return modelId; }
    public String getModelVersion() { return modelVersion; }
    public AssetClass getAssetClass() { return assetClass; }
    public String getResearchCategoryCode() { return researchCategoryCode; }
    public String getTargetMetric() { return targetMetric; }
    public String getArtifactFileName() { return artifactFileName; }
    public String getArtifactSha256() { return artifactSha256; }
    public String getFeatureContractVersion() { return featureContractVersion; }
    public String getTrainingDatasetProvenance() { return trainingDatasetProvenance; }
    public String getEvaluationReportPath() { return evaluationReportPath; }
    public Boolean getUnseenHospitalCompatible() { return unseenHospitalCompatible; }
    public Boolean getApprovedForOperationalUse() { return approvedForOperationalUse; }
    public Boolean getFrozen() { return frozen; }
    public LocalDateTime getRegisteredAt() { return registeredAt; }
}
