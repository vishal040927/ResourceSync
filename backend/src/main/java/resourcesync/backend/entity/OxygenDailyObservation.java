package resourcesync.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;

@Entity
@Table(
    name = "oxygen_daily_observations",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_oxygen_obs_res_date_mode",
        columnNames = {"resource_id", "observation_date", "dataset_mode"}
    )
)
public class OxygenDailyObservation {

    public static final String GENUINE_HOSPITAL = "GENUINE_HOSPITAL";
    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @Column(name = "observation_date", nullable = false)
    private LocalDate observationDate;

    @Column(name = "dataset_mode", nullable = false, length = 30)
    private String datasetMode = GENUINE_HOSPITAL;

    @Column(name = "unit_of_measurement", nullable = false, length = 30)
    private String unitOfMeasurement;

    @Column(name = "opening_stock")
    private Double openingStock;

    @Column(name = "replenishment_received")
    private Double replenishmentReceived;

    @Column(name = "consumption_quantity")
    private Double consumptionQuantity;

    @Column(name = "demand_quantity")
    private Double demandQuantity;

    @Column(name = "unmet_demand_quantity")
    private Double unmetDemandQuantity;

    @Column(name = "loss_quantity")
    private Double lossQuantity;

    @Column(name = "audit_adjustment_signed")
    private Double auditAdjustmentSigned;

    @Column(name = "closing_stock")
    private Double closingStock;

    @Column(name = "empty_cylinders_on_hand")
    private Integer emptyCylindersOnHand;

    @Column(name = "flow_unit", length = 30)
    private String flowUnit;

    @Column(name = "avg_flow_rate")
    private Double avgFlowRate;

    @Column(name = "peak_flow_rate")
    private Double peakFlowRate;

    @Column(name = "uptime_hours")
    private Double uptimeHours;

    @Column(name = "supplier_order_placed_qty")
    private Double supplierOrderPlacedQty;

    @Column(name = "expected_delivery_date")
    private LocalDate expectedDeliveryDate;

    @Column(name = "actual_lead_time_days")
    private Double actualLeadTimeDays;

    @Column(name = "data_reliability", nullable = false, length = 30)
    private String dataReliability;

    @Column(name = "data_source", nullable = false, length = 150)
    private String dataSource;

    @Column(name = "remarks", length = 500)
    private String remarks;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "import_batch_id")
    private ImportBatch importBatch;

    @Column(name = "verification_status", nullable = false, length = 20)
    private String verificationStatus = PENDING;

    @Column(name = "verified_by", length = 100)
    private String verifiedBy;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    @Column(name = "rejection_reason_code", length = 40)
    private String rejectionReasonCode;

    @Column(name = "verification_remarks", length = 500)
    private String verificationRemarks;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private LocalDateTime recordedAt;

    @PrePersist
    protected void onCreate() {
        recordedAt = LocalDateTime.now();
        if (datasetMode == null || datasetMode.isBlank()) {
            datasetMode = GENUINE_HOSPITAL;
        }
        if (verificationStatus == null || verificationStatus.isBlank()) {
            verificationStatus = PENDING;
        }
        verificationStatus = verificationStatus.trim().toUpperCase(Locale.ROOT);
    }

    public Long getId() { return id; }
    public Resource getResource() { return resource; }
    public void setResource(Resource resource) { this.resource = resource; }
    public LocalDate getObservationDate() { return observationDate; }
    public void setObservationDate(LocalDate observationDate) { this.observationDate = observationDate; }
    public String getDatasetMode() { return datasetMode; }
    public void setDatasetMode(String datasetMode) { this.datasetMode = datasetMode; }
    public String getUnitOfMeasurement() { return unitOfMeasurement; }
    public void setUnitOfMeasurement(String unitOfMeasurement) { this.unitOfMeasurement = unitOfMeasurement; }
    public Double getOpeningStock() { return openingStock; }
    public void setOpeningStock(Double openingStock) { this.openingStock = openingStock; }
    public Double getReplenishmentReceived() { return replenishmentReceived; }
    public void setReplenishmentReceived(Double replenishmentReceived) { this.replenishmentReceived = replenishmentReceived; }
    public Double getConsumptionQuantity() { return consumptionQuantity; }
    public void setConsumptionQuantity(Double consumptionQuantity) { this.consumptionQuantity = consumptionQuantity; }
    public Double getDemandQuantity() { return demandQuantity; }
    public void setDemandQuantity(Double demandQuantity) { this.demandQuantity = demandQuantity; }
    public Double getUnmetDemandQuantity() { return unmetDemandQuantity; }
    public void setUnmetDemandQuantity(Double unmetDemandQuantity) { this.unmetDemandQuantity = unmetDemandQuantity; }
    public Double getLossQuantity() { return lossQuantity; }
    public void setLossQuantity(Double lossQuantity) { this.lossQuantity = lossQuantity; }
    public Double getAuditAdjustmentSigned() { return auditAdjustmentSigned; }
    public void setAuditAdjustmentSigned(Double auditAdjustmentSigned) { this.auditAdjustmentSigned = auditAdjustmentSigned; }
    public Double getClosingStock() { return closingStock; }
    public void setClosingStock(Double closingStock) { this.closingStock = closingStock; }
    public Integer getEmptyCylindersOnHand() { return emptyCylindersOnHand; }
    public void setEmptyCylindersOnHand(Integer emptyCylindersOnHand) { this.emptyCylindersOnHand = emptyCylindersOnHand; }
    public String getFlowUnit() { return flowUnit; }
    public void setFlowUnit(String flowUnit) { this.flowUnit = flowUnit; }
    public Double getAvgFlowRate() { return avgFlowRate; }
    public void setAvgFlowRate(Double avgFlowRate) { this.avgFlowRate = avgFlowRate; }
    public Double getPeakFlowRate() { return peakFlowRate; }
    public void setPeakFlowRate(Double peakFlowRate) { this.peakFlowRate = peakFlowRate; }
    public Double getUptimeHours() { return uptimeHours; }
    public void setUptimeHours(Double uptimeHours) { this.uptimeHours = uptimeHours; }
    public Double getSupplierOrderPlacedQty() { return supplierOrderPlacedQty; }
    public void setSupplierOrderPlacedQty(Double supplierOrderPlacedQty) { this.supplierOrderPlacedQty = supplierOrderPlacedQty; }
    public LocalDate getExpectedDeliveryDate() { return expectedDeliveryDate; }
    public void setExpectedDeliveryDate(LocalDate expectedDeliveryDate) { this.expectedDeliveryDate = expectedDeliveryDate; }
    public Double getActualLeadTimeDays() { return actualLeadTimeDays; }
    public void setActualLeadTimeDays(Double actualLeadTimeDays) { this.actualLeadTimeDays = actualLeadTimeDays; }
    public String getDataReliability() { return dataReliability; }
    public void setDataReliability(String dataReliability) { this.dataReliability = dataReliability; }
    public String getDataSource() { return dataSource; }
    public void setDataSource(String dataSource) { this.dataSource = dataSource; }
    public String getRemarks() { return remarks; }
    public void setRemarks(String remarks) { this.remarks = remarks; }
    public ImportBatch getImportBatch() { return importBatch; }
    public void setImportBatch(ImportBatch importBatch) { this.importBatch = importBatch; }
    public String getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(String verificationStatus) { this.verificationStatus = verificationStatus; }
    public String getVerifiedBy() { return verifiedBy; }
    public void setVerifiedBy(String verifiedBy) { this.verifiedBy = verifiedBy; }
    public LocalDateTime getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(LocalDateTime verifiedAt) { this.verifiedAt = verifiedAt; }
    public String getRejectionReasonCode() { return rejectionReasonCode; }
    public void setRejectionReasonCode(String rejectionReasonCode) { this.rejectionReasonCode = rejectionReasonCode; }
    public String getVerificationRemarks() { return verificationRemarks; }
    public void setVerificationRemarks(String verificationRemarks) { this.verificationRemarks = verificationRemarks; }
    public LocalDateTime getRecordedAt() { return recordedAt; }
}
