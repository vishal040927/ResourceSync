package resourcesync.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "resource_dependencies")
public class ResourceDependency {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_resource_id", nullable = false)
    private Resource sourceResource;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "required_resource_id", nullable = false)
    private Resource requiredResource;

    @Column(name = "dependency_type", nullable = false, length = 40)
    private String dependencyType;

    @Column(name = "required_per_source_unit")
    private Double requiredPerSourceUnit;

    @Column(name = "ratio_unit_description", length = 150)
    private String ratioUnitDescription;

    @Column(name = "ratio_basis_note", length = 500)
    private String ratioBasisNote;

    @Column(name = "clinically_verified_by", length = 100)
    private String clinicallyVerifiedBy;

    @Column(name = "clinically_verified_at")
    private LocalDateTime clinicallyVerifiedAt;

    @Column(name = "active", nullable = false)
    private Boolean active = true;

    @Column(name = "created_by", nullable = false, length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
        if (active == null) active = true;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Resource getSourceResource() { return sourceResource; }
    public void setSourceResource(Resource sourceResource) { this.sourceResource = sourceResource; }
    public Resource getRequiredResource() { return requiredResource; }
    public void setRequiredResource(Resource requiredResource) { this.requiredResource = requiredResource; }
    public String getDependencyType() { return dependencyType; }
    public void setDependencyType(String dependencyType) { this.dependencyType = dependencyType; }
    public Double getRequiredPerSourceUnit() { return requiredPerSourceUnit; }
    public void setRequiredPerSourceUnit(Double requiredPerSourceUnit) { this.requiredPerSourceUnit = requiredPerSourceUnit; }
    public String getRatioUnitDescription() { return ratioUnitDescription; }
    public void setRatioUnitDescription(String ratioUnitDescription) { this.ratioUnitDescription = ratioUnitDescription; }
    public String getRatioBasisNote() { return ratioBasisNote; }
    public void setRatioBasisNote(String ratioBasisNote) { this.ratioBasisNote = ratioBasisNote; }
    public String getClinicallyVerifiedBy() { return clinicallyVerifiedBy; }
    public void setClinicallyVerifiedBy(String clinicallyVerifiedBy) { this.clinicallyVerifiedBy = clinicallyVerifiedBy; }
    public LocalDateTime getClinicallyVerifiedAt() { return clinicallyVerifiedAt; }
    public void setClinicallyVerifiedAt(LocalDateTime clinicallyVerifiedAt) { this.clinicallyVerifiedAt = clinicallyVerifiedAt; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
