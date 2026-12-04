package com.devcollab.devcollab.service;

import com.devcollab.devcollab.entity.*;
import com.devcollab.devcollab.exception.ForbiddenException;
import com.devcollab.devcollab.exception.ResourceNotFoundException;
import com.devcollab.devcollab.repository.ProjectRepository;
import com.devcollab.devcollab.repository.WorkspaceMemberRepository;
import com.devcollab.devcollab.repository.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;

/**
 * Centralized workspace RBAC and project-level tenant/visibility enforcement.
 */
@Component
@RequiredArgsConstructor
public class WorkspaceAccessService {

    private static final Set<WorkspaceRole> WRITE_ROLES =
            EnumSet.of(WorkspaceRole.OWNER, WorkspaceRole.ADMIN, WorkspaceRole.MEMBER);
    private static final Set<WorkspaceRole> ADMIN_ROLES =
            EnumSet.of(WorkspaceRole.OWNER, WorkspaceRole.ADMIN);

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final ProjectRepository projectRepository;

    public Workspace requireWorkspace(String workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
    }

    public WorkspaceMember requireMember(String workspaceId, String userId) {
        requireWorkspace(workspaceId);
        return workspaceMemberRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .orElseThrow(() -> new ForbiddenException("You are not a member of this workspace"));
    }

    public WorkspaceMember requireWriteAccess(String workspaceId, String userId) {
        WorkspaceMember member = requireMember(workspaceId, userId);
        if (!WRITE_ROLES.contains(member.getRole())) {
            throw new ForbiddenException("Viewers do not have write permission");
        }
        return member;
    }

    public WorkspaceMember requireAdminOrOwner(String workspaceId, String userId) {
        WorkspaceMember member = requireMember(workspaceId, userId);
        if (!ADMIN_ROLES.contains(member.getRole())) {
            throw new ForbiddenException("You don't have permission to perform this action");
        }
        return member;
    }

    public WorkspaceMember requireOwner(String workspaceId, String userId) {
        WorkspaceMember member = requireMember(workspaceId, userId);
        if (member.getRole() != WorkspaceRole.OWNER) {
            throw new ForbiddenException("Only the workspace owner can perform this action");
        }
        return member;
    }

    public Project requireProjectInWorkspace(String workspaceId, String projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        if (!project.getWorkspace().getId().equals(workspaceId)) {
            throw new ResourceNotFoundException("Project not found");
        }
        return project;
    }

    public Project requireReadableProject(String projectId, String userId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        WorkspaceMember member = requireMember(project.getWorkspace().getId(), userId);
        verifyProjectVisibility(project, member, userId);
        return project;
    }

    public ProjectAccess requireWritableProject(String projectId, String userId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        WorkspaceMember member = requireWriteAccess(project.getWorkspace().getId(), userId);
        verifyProjectVisibility(project, member, userId);
        return new ProjectAccess(project, member);
    }

    public boolean canAccessProject(Project project, WorkspaceMember member, String userId) {
        if (project.getVisibility() == ProjectVisibility.PUBLIC) {
            return true;
        }
        return ADMIN_ROLES.contains(member.getRole())
                || project.getCreatedBy().getId().equals(userId);
    }

    public void verifyProjectVisibility(Project project, WorkspaceMember member, String userId) {
        if (!canAccessProject(project, member, userId)) {
            throw new ForbiddenException("You don't have access to this private project");
        }
    }

    public record ProjectAccess(Project project, WorkspaceMember member) {}
}
