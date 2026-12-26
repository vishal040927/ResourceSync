
package resourcesync.backend.security;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import org.springframework.security.core.authority.SimpleGrantedAuthority;

@SpringBootTest
@AutoConfigureMockMvc
class RoleAuthorizationTests {

    @Autowired
    private MockMvc mockMvc;

    private static final String[] ROLES = {
            "ANALYST",
            "MANAGER",
            "ADMIN"
    };

    private org.springframework.test.web.servlet.request.RequestPostProcessor
    authenticateAs(String role) {

        return jwt().jwt(token -> token
                .subject("test-" + role.toLowerCase())
                .claim("role", role))
                .authorities(List.of(
                        new SimpleGrantedAuthority("ROLE_" + role)
                ));
    }

    @Test
    void allRolesCanViewOperationalResources() throws Exception {

        for (String role : ROLES) {
            mockMvc.perform(
                    get("/api/resources")
                            .with(authenticateAs(role))
            ).andExpect(status().isOk());
        }
    }

    @Test
    void onlyAdminCanViewUserManagement() throws Exception {

        mockMvc.perform(
                get("/api/admin/users")
                        .with(authenticateAs("ANALYST"))
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                get("/api/admin/users")
                        .with(authenticateAs("MANAGER"))
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                get("/api/admin/users")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isOk());
    }

    @Test
    void retiredSnapshotVerificationApproveIsDeniedForAllRoles() throws Exception {
        for (String role : ROLES) {
            mockMvc.perform(
                    post("/api/snapshot-verification/999999/approve")
                            .with(authenticateAs(role))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}")
            ).andExpect(status().isForbidden());
        }
    }

    @Test
    void categoryCreationAndModificationAreDeniedForAllRoles() throws Exception {
        for (String role : ROLES) {
            mockMvc.perform(
                    post("/api/resource-categories")
                            .with(authenticateAs(role))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}")
            ).andExpect(status().isForbidden());
        }
    }

    @Test
    void directResourceStatusOverwriteIsDeniedForAllRoles() throws Exception {
        for (String role : ROLES) {
            mockMvc.perform(
                    post("/api/resource-status")
                            .with(authenticateAs(role))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}")
            ).andExpect(status().isForbidden());
        }
    }

    @Test
    void mlPredictionAndShortageRiskEndpointsAreDisabledByFeatureFlag() throws Exception {
        for (String role : ROLES) {
            mockMvc.perform(
                    post("/api/ml-integration/forecast/predict")
                            .param("resourceId", "1")
                            .with(authenticateAs(role))
            ).andExpect(status().isServiceUnavailable());

            mockMvc.perform(
                    post("/api/ml-integration/dataset/features")
                            .with(authenticateAs(role))
            ).andExpect(status().isServiceUnavailable());

            mockMvc.perform(
                    post("/api/shortage-risk/assess-all")
                            .with(authenticateAs(role))
            ).andExpect(status().isServiceUnavailable());
        }
    }

    @Test
    void onlyAdminCanWriteProfilesAndResearchMappings() throws Exception {
        mockMvc.perform(
                put("/api/resources/1/profile/bed")
                        .with(authenticateAs("ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bedSubtype\":\"ICU_ADULT\"}")
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                put("/api/resources/1/profile/bed")
                        .with(authenticateAs("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bedSubtype\":\"ICU_ADULT\"}")
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                patch("/api/resources/1/profile/capacity-attestation")
                        .with(authenticateAs("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verifiedCapacity\":10,\"remarks\":\"test\"}")
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                post("/api/research-mappings")
                        .with(authenticateAs("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                post("/api/observation-verification/BED/999999/approve")
                        .with(authenticateAs("ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                post("/api/observation-verification/BED/999999/reject")
                        .with(authenticateAs("ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rejectionReasonCode\":\"OTHER\",\"verificationRemarks\":\"no\"}")
        ).andExpect(status().isForbidden());
    }

    @Test
    void retiredSnapshotVerificationRejectIsDeniedForAllRoles() throws Exception {
        for (String role : ROLES) {
            mockMvc.perform(
                    post("/api/snapshot-verification/999999/reject")
                            .with(authenticateAs(role))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}")
            ).andExpect(status().isForbidden());
        }
    }

    @Test
    void onlyManagerAndAdminCanRecordShortageActions() throws Exception {

        mockMvc.perform(
                post("/api/shortage-alerts/999999/action")
                        .with(authenticateAs("ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                post("/api/shortage-alerts/999999/action")
                        .with(authenticateAs("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isBadRequest());

        mockMvc.perform(
                post("/api/shortage-alerts/999999/action")
                        .with(authenticateAs("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isBadRequest());
    }

    @Test
    void allRolesCanMarkAlertsViewedAndOnlyManagerAndAdminCanResolve()
            throws Exception {

        mockMvc.perform(
                post("/api/shortage-alerts/999999/view")
        ).andExpect(status().isUnauthorized());

        for (String role : ROLES) {
            int viewStatus = mockMvc.perform(
                    post("/api/shortage-alerts/999999/view")
                            .with(authenticateAs(role))
            ).andReturn().getResponse().getStatus();

            assertNotEquals(
                    403,
                    viewStatus,
                    role + " should be authorized to mark alerts viewed"
            );
        }

        mockMvc.perform(
                post("/api/shortage-alerts/999999/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isUnauthorized());

        mockMvc.perform(
                post("/api/shortage-alerts/999999/resolve")
                        .with(authenticateAs("ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isForbidden());

        int managerResolve = mockMvc.perform(
                post("/api/shortage-alerts/999999/resolve")
                        .with(authenticateAs("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andReturn().getResponse().getStatus();

        assertNotEquals(
                403,
                managerResolve,
                "MANAGER must be authorized to resolve alerts"
        );

        int adminResolve = mockMvc.perform(
                post("/api/shortage-alerts/999999/resolve")
                        .with(authenticateAs("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andReturn().getResponse().getStatus();

        assertNotEquals(
                403,
                adminResolve,
                "ADMIN must be authorized to resolve alerts"
        );
    }

    @Test
    void allRolesCanReadOperationalSnapshotHistory() throws Exception {
        mockMvc.perform(
                get("/api/resource-snapshots")
        ).andExpect(status().isUnauthorized());

        for (String role : ROLES) {
            mockMvc.perform(
                    get("/api/resource-snapshots")
                            .param("datasetMode", "GENUINE_HOSPITAL")
                            .with(authenticateAs(role))
            ).andExpect(status().isOk());
        }
    }

    @Test
    void allRolesAreBlockedFromModelTraining() throws Exception {

        for (String role : ROLES) {
            mockMvc.perform(
                    post("/api/ml-integration/forecast/train")
                            .with(authenticateAs(role))
            ).andExpect(status().isForbidden());
        }
    }

    @Test
    void allRolesAreBlockedFromModelEvaluation() throws Exception {

        for (String role : ROLES) {
            mockMvc.perform(
                    post("/api/ml-integration/forecast/evaluate")
                            .with(authenticateAs(role))
            ).andExpect(status().isForbidden());
        }
    }

    @Test
    void onlyAdminCanRegisterResources() throws Exception {

        mockMvc.perform(
                post("/api/resources")
                        .with(authenticateAs("ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                post("/api/resources")
                        .with(authenticateAs("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isForbidden());

        int adminStatus = mockMvc.perform(
                post("/api/resources")
                        .with(authenticateAs("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andReturn().getResponse().getStatus();

        assertNotEquals(
                403,
                adminStatus,
                "ADMIN must be authorized to register resources"
        );
    }

    @Test
    void allRolesCanAccessCsvUploadEndpoint() throws Exception {

        for (String role : ROLES) {

            int responseStatus = mockMvc.perform(
                    post("/api/import-batches/upload")
                            .with(authenticateAs(role))
                            .contentType(MediaType.MULTIPART_FORM_DATA)
            ).andReturn().getResponse().getStatus();

            assertNotEquals(
                    403,
                    responseStatus,
                    role + " should be authorized to upload CSV files"
            );
        }
    }

    @Test
    void allRolesCanPrepareRecommendations() throws Exception {

        for (String role : ROLES) {

            int responseStatus = mockMvc.perform(
                    post("/api/interventions/recommendations")
                            .with(authenticateAs(role))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}")
            ).andReturn().getResponse().getStatus();

            assertNotEquals(
                    403,
                    responseStatus,
                    role + " should be authorized to prepare recommendations"
            );
        }
    }

    @Test
    void onlyAdminCanUpdateResourceConfiguration() throws Exception {

        mockMvc.perform(
                put("/api/resources/999999")
                        .with(authenticateAs("ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                put("/api/resources/999999")
                        .with(authenticateAs("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isForbidden());

        int adminStatus = mockMvc.perform(
                put("/api/resources/999999")
                        .with(authenticateAs("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andReturn().getResponse().getStatus();

        assertNotEquals(
                403,
                adminStatus,
                "ADMIN must be authorized to update resource configuration"
        );
    }

    @Test
    void managerCanUpdateOnlySafetyThreshold() throws Exception {

        mockMvc.perform(
                patch("/api/resources/999999/safety-threshold")
                        .with(authenticateAs("ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"safetyThresholdPercentage\":35.0}")
        ).andExpect(status().isForbidden());

        int managerStatus = mockMvc.perform(
                patch("/api/resources/999999/safety-threshold")
                        .with(authenticateAs("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"safetyThresholdPercentage\":35.0}")
        ).andReturn().getResponse().getStatus();

        assertNotEquals(
                403,
                managerStatus,
                "MANAGER must be authorized to update safety thresholds"
        );

        int adminStatus = mockMvc.perform(
                patch("/api/resources/999999/safety-threshold")
                        .with(authenticateAs("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"safetyThresholdPercentage\":35.0}")
        ).andReturn().getResponse().getStatus();

        assertNotEquals(
                403,
                adminStatus,
                "ADMIN must be authorized to update safety thresholds"
        );
    }

    @Test
    void onlyAdminCanDeactivateResources() throws Exception {

        mockMvc.perform(
                patch("/api/resources/999999/deactivate")
                        .with(authenticateAs("ANALYST"))
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                patch("/api/resources/999999/deactivate")
                        .with(authenticateAs("MANAGER"))
        ).andExpect(status().isForbidden());

        int adminStatus = mockMvc.perform(
                patch("/api/resources/999999/deactivate")
                        .with(authenticateAs("ADMIN"))
        ).andReturn().getResponse().getStatus();

        assertNotEquals(
                403,
                adminStatus,
                "ADMIN must be authorized to deactivate resources"
        );
    }

    @Test
    void retiredSnapshotVerificationQueueIsDeniedForAllRoles()
            throws Exception {

        for (String role : ROLES) {
            mockMvc.perform(
                    get("/api/snapshot-verification/pending")
                            .with(authenticateAs(role))
            ).andExpect(status().isForbidden());
        }
    }

    @Test
    void unauthenticatedUsersCannotAccessSnapshotVerification()
            throws Exception {

        mockMvc.perform(
                get("/api/snapshot-verification/pending")
        ).andExpect(status().isUnauthorized());

        mockMvc.perform(
                post("/api/snapshot-verification/999999/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andExpect(status().isUnauthorized());
    }
}
