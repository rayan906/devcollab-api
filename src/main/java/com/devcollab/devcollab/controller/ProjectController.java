package com.devcollab.devcollab.controller;

import com.devcollab.devcollab.dto.request.ProjectRequest;
import com.devcollab.devcollab.dto.response.ApiResponse;
import com.devcollab.devcollab.dto.response.ProjectResponse;
import com.devcollab.devcollab.service.ProjectService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/projects")
@RequiredArgsConstructor
@Tag(name = "Projects", description = "Workspace-scoped project management and visibility controls")
public class ProjectController {

    private final ProjectService projectService;

    @Operation(summary = "Create a project inside a workspace (OWNER/ADMIN)")
    @PostMapping
    public ResponseEntity<ApiResponse<ProjectResponse>> createProject(
            @PathVariable String workspaceId,
            @Valid @RequestBody ProjectRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Project created", projectService.createProject(workspaceId, request)));
    }

    @Operation(summary = "List accessible projects in a workspace")
    @GetMapping
    public ResponseEntity<ApiResponse<List<ProjectResponse>>> getProjects(
            @PathVariable String workspaceId) {
        return ResponseEntity.ok(ApiResponse.success("Projects fetched", projectService.getProjects(workspaceId)));
    }

    @Operation(summary = "Get a project by ID")
    @GetMapping("/{projectId}")
    public ResponseEntity<ApiResponse<ProjectResponse>> getProject(
            @PathVariable String workspaceId,
            @PathVariable String projectId) {
        return ResponseEntity.ok(ApiResponse.success("Project fetched", projectService.getProject(workspaceId, projectId)));
    }

    @Operation(summary = "Update a project (OWNER/ADMIN)")
    @PutMapping("/{projectId}")
    public ResponseEntity<ApiResponse<ProjectResponse>> updateProject(
            @PathVariable String workspaceId,
            @PathVariable String projectId,
            @Valid @RequestBody ProjectRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Project updated", projectService.updateProject(workspaceId, projectId, request)));
    }

    @Operation(summary = "Delete a project (OWNER/ADMIN)")
    @DeleteMapping("/{projectId}")
    public ResponseEntity<ApiResponse<Void>> deleteProject(
            @PathVariable String workspaceId,
            @PathVariable String projectId) {
        projectService.deleteProject(workspaceId, projectId);
        return ResponseEntity.ok(ApiResponse.success("Project deleted", null));
    }
}