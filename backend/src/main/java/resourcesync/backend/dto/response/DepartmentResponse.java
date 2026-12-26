
package resourcesync.backend.dto.response;

import java.time.LocalDateTime;

public class DepartmentResponse {

    private Long id;
    private String departmentName;
    private String departmentCode;
    private String description;
    private boolean active;
    private Long hospitalId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public DepartmentResponse() {
    }

    public DepartmentResponse(
            Long id,
            String departmentName,
            String departmentCode,
            String description,
            boolean active,
            Long hospitalId,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {

        this.id = id;
        this.departmentName = departmentName;
        this.departmentCode = departmentCode;
        this.description = description;
        this.active = active;
        this.hospitalId = hospitalId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public Long getId() {
        return id;
    }

    public String getDepartmentName() {
        return departmentName;
    }

    public String getDepartmentCode() {
        return departmentCode;
    }

    public String getDescription() {
        return description;
    }

    public boolean isActive() {
        return active;
    }

    public Long getHospitalId() {
        return hospitalId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
