package com.devcollab.devcollab;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DevCollabIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void openApiDocsAndActuatorHealthAreAccessible() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("DevCollab API"));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/workspaces"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void fullMultiTenantRbacFilteringAndRefreshRotationFlow() throws Exception {
        // 1. Register Owner, Member, Viewer, and Outsider
        JsonNode ownerAuth = registerUser("Owner User", "owner@devcollab.test", "Password123!");
        JsonNode viewerAuth = registerUser("Viewer User", "viewer@devcollab.test", "Password123!");
        JsonNode outsiderAuth = registerUser("Outsider User", "outsider@devcollab.test", "Password123!");

        String ownerToken = ownerAuth.get("accessToken").asText();
        String ownerRefresh = ownerAuth.get("refreshToken").asText();
        String ownerId = ownerAuth.get("user").get("id").asText();
        String viewerToken = viewerAuth.get("accessToken").asText();
        String outsiderToken = outsiderAuth.get("accessToken").asText();

        // 2. Refresh token rotation & replay detection
        MvcResult refreshRes = mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refreshToken": "%s"}
                                """.formatted(ownerRefresh)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andReturn();

        JsonNode rotatedData = objectMapper.readTree(refreshRes.getResponse().getContentAsString()).get("data");
        ownerToken = rotatedData.get("accessToken").asText();

        // Reusing the old refresh token must fail with 401
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refreshToken": "%s"}
                                """.formatted(ownerRefresh)))
                .andExpect(status().isUnauthorized());

        // 3. Create Workspace A (Owner) and Workspace B (Outsider)
        String workspaceAId = createWorkspace(ownerToken, "Core Platform");
        String workspaceBId = createWorkspace(outsiderToken, "External Org");

        // Invite viewer as VIEWER to Workspace A
        mockMvc.perform(post("/api/workspaces/{id}/invite", workspaceAId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "viewer@devcollab.test", "role": "VIEWER"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.role").value("VIEWER"));

        // 4. Create public and private projects in Workspace A, plus a project in Workspace B
        String publicProjectId = createProject(ownerToken, workspaceAId, "Public API", "PUBLIC");
        String privateProjectId = createProject(ownerToken, workspaceAId, "Secret Vault", "PRIVATE");
        String outsiderProjectId = createProject(outsiderToken, workspaceBId, "Outsider Project", "PUBLIC");

        // Cross-tenant IDOR check: Owner (member of A) cannot access B's project via Workspace A path
        mockMvc.perform(get("/api/workspaces/{wsId}/projects/{pId}", workspaceAId, outsiderProjectId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNotFound());

        // Viewer sees only PUBLIC projects, and is forbidden from reading PRIVATE project
        mockMvc.perform(get("/api/workspaces/{wsId}/projects", workspaceAId)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(publicProjectId));

        mockMvc.perform(get("/api/workspaces/{wsId}/projects/{pId}", workspaceAId, privateProjectId)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());

        // 5. Create tasks & verify VIEWER write restriction
        mockMvc.perform(post("/api/projects/{projectId}/tasks", publicProjectId)
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Viewer Hack Task"}
                                """))
                .andExpect(status().isForbidden());

        String task1Id = createTask(ownerToken, publicProjectId,
                "Implement Redis Cache", "HIGH", "IN_PROGRESS", ownerId);
        createTask(ownerToken, publicProjectId,
                "Write README Docs", "LOW", "TODO", null);

        // Combined JPA Specification filtering + pagination + search
        mockMvc.perform(get("/api/projects/{projectId}/tasks", publicProjectId)
                        .header("Authorization", "Bearer " + viewerToken)
                        .param("status", "IN_PROGRESS")
                        .param("priority", "HIGH")
                        .param("search", "redis")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(task1Id));

        // Outsider cannot read comments or activity log for Workspace A's task
        mockMvc.perform(get("/api/tasks/{taskId}/comments", task1Id)
                        .header("Authorization", "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/tasks/{taskId}/activity", task1Id)
                        .header("Authorization", "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());

        // Owner adds a comment and verifies audit log
        mockMvc.perform(post("/api/tasks/{taskId}/comments", task1Id)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content": "Cache TTL set to 10 minutes"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.content").value("Cache TTL set to 10 minutes"));

        mockMvc.perform(get("/api/tasks/{taskId}/activity", task1Id)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)));
    }

    private JsonNode registerUser(String name, String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "%s", "email": "%s", "password": "%s"}
                                """.formatted(name, email, password)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    private String createWorkspace(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/workspaces")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "%s", "description": "Workspace"}
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("id").asText();
    }

    private String createProject(String token, String workspaceId, String name, String visibility) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/workspaces/{wsId}/projects", workspaceId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "%s", "description": "Project", "visibility": "%s"}
                                """.formatted(name, visibility)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("id").asText();
    }

    private String createTask(String token, String projectId, String title,
                              String priority, String status, String assigneeId) throws Exception {
        String assigneeField = assigneeId != null ? ", \"assigneeId\": \"" + assigneeId + "\"" : "";
        MvcResult result = mockMvc.perform(post("/api/projects/{pId}/tasks", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "priority": "%s", "status": "%s"%s}
                                """.formatted(title, priority, status, assigneeField)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("id").asText();
    }
}
