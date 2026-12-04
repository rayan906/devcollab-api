package com.devcollab.devcollab.controller;

import com.devcollab.devcollab.dto.request.InviteMemberRequest;
import com.devcollab.devcollab.dto.request.WorkspaceRequest;
import com.devcollab.devcollab.dto.response.ApiResponse;
import com.devcollab.devcollab.dto.response.WorkspaceMemberResponse;
import com.devcollab.devcollab.dto.response.WorkspaceResponse;
import com.devcollab.devcollab.service.WorkspaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/workspaces")
@RequiredArgsConstructor
@Tag(name = "Workspaces", description = "Multi-tenant workspace management, membership, and RBAC")
public class WorkspaceController {

    private final WorkspaceService workspaceService;

    @Operation(summary = "Create a new workspace (caller becomes OWNER)")
    @PostMapping
    public ResponseEntity<ApiResponse<WorkspaceResponse>> createWorkspace(
            @Valid @RequestBody WorkspaceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Workspace created", workspaceService.createWorkspace(request)));
    }

    @Operation(summary = "List workspaces the authenticated user belongs to")
    @GetMapping
    public ResponseEntity<ApiResponse<List<WorkspaceResponse>>> getMyWorkspaces() {
        return ResponseEntity.ok(ApiResponse.success("Workspaces fetched", workspaceService.getMyWorkspaces()));
    }

    @Operation(summary = "Get workspace metadata (cached in Redis)")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<WorkspaceResponse>> getWorkspace(@PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.success("Workspace fetched", workspaceService.getWorkspace(id)));
    }

    @Operation(summary = "Update workspace metadata (OWNER/ADMIN)")
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<WorkspaceResponse>> updateWorkspace(
            @PathVariable String id,
            @Valid @RequestBody WorkspaceRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Workspace updated", workspaceService.updateWorkspace(id, request)));
    }

    @Operation(summary = "Delete a workspace (OWNER only)")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteWorkspace(@PathVariable String id) {
        workspaceService.deleteWorkspace(id);
        return ResponseEntity.ok(ApiResponse.success("Workspace deleted", null));
    }

    @Operation(summary = "Invite an existing user to a workspace (OWNER/ADMIN)")
    @PostMapping("/{id}/invite")
    public ResponseEntity<ApiResponse<WorkspaceMemberResponse>> inviteMember(
            @PathVariable String id,
            @Valid @RequestBody InviteMemberRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Member invited", workspaceService.inviteMember(id, request)));
    }

    @Operation(summary = "List workspace members (cached in Redis)")
    @GetMapping("/{id}/members")
    public ResponseEntity<ApiResponse<List<WorkspaceMemberResponse>>> getMembers(@PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.success("Members fetched", workspaceService.getMembers(id)));
    }

    @Operation(summary = "Remove a member from a workspace (OWNER/ADMIN)")
    @DeleteMapping("/{id}/members/{userId}")
    public ResponseEntity<ApiResponse<Void>> removeMember(
            @PathVariable String id,
            @PathVariable String userId) {
        workspaceService.removeMember(id, userId);
        return ResponseEntity.ok(ApiResponse.success("Member removed", null));
    }
}