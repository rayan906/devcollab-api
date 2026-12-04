package com.devcollab.devcollab.service.impl;

import com.devcollab.devcollab.dto.request.ProjectRequest;
import com.devcollab.devcollab.dto.response.ProjectResponse;
import com.devcollab.devcollab.entity.*;
import com.devcollab.devcollab.repository.ProjectRepository;
import com.devcollab.devcollab.service.ProjectService;
import com.devcollab.devcollab.service.WorkspaceAccessService;
import com.devcollab.devcollab.util.SecurityUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ProjectServiceImpl implements ProjectService {

    private final ProjectRepository projectRepository;
    private final WorkspaceAccessService workspaceAccessService;
    private final SecurityUtil securityUtil;

    @Override
    @Transactional
    public ProjectResponse createProject(String workspaceId, ProjectRequest request) {
        User currentUser = securityUtil.getCurrentUser();
        workspaceAccessService.requireAdminOrOwner(workspaceId, currentUser.getId());
        Workspace workspace = workspaceAccessService.requireWorkspace(workspaceId);

        Project project = Project.builder()
                .name(request.getName().trim())
                .description(request.getDescription())
                .workspace(workspace)
                .createdBy(currentUser)
                .status(request.getStatus() != null ? request.getStatus() : ProjectStatus.ACTIVE)
                .visibility(request.getVisibility() != null
                        ? request.getVisibility() : ProjectVisibility.PUBLIC)
                .build();

        return mapToResponse(projectRepository.save(project));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectResponse> getProjects(String workspaceId) {
        String currentUserId = securityUtil.getCurrentUserId();
        WorkspaceMember member = workspaceAccessService.requireMember(workspaceId, currentUserId);

        return projectRepository.findAllByWorkspaceId(workspaceId)
                .stream()
                .filter(project -> workspaceAccessService.canAccessProject(project, member, currentUserId))
                .map(this::mapToResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectResponse getProject(String workspaceId, String projectId) {
        String currentUserId = securityUtil.getCurrentUserId();
        WorkspaceMember member = workspaceAccessService.requireMember(workspaceId, currentUserId);
        Project project = workspaceAccessService.requireProjectInWorkspace(workspaceId, projectId);
        workspaceAccessService.verifyProjectVisibility(project, member, currentUserId);
        return mapToResponse(project);
    }

    @Override
    @Transactional
    public ProjectResponse updateProject(String workspaceId, String projectId, ProjectRequest request) {
        String currentUserId = securityUtil.getCurrentUserId();
        workspaceAccessService.requireAdminOrOwner(workspaceId, currentUserId);
        Project project = workspaceAccessService.requireProjectInWorkspace(workspaceId, projectId);

        project.setName(request.getName().trim());
        project.setDescription(request.getDescription());
        if (request.getVisibility() != null) {
            project.setVisibility(request.getVisibility());
        }
        if (request.getStatus() != null) {
            project.setStatus(request.getStatus());
        }

        return mapToResponse(projectRepository.save(project));
    }

    @Override
    @Transactional
    public void deleteProject(String workspaceId, String projectId) {
        String currentUserId = securityUtil.getCurrentUserId();
        workspaceAccessService.requireAdminOrOwner(workspaceId, currentUserId);
        Project project = workspaceAccessService.requireProjectInWorkspace(workspaceId, projectId);
        projectRepository.delete(project);
    }

    private ProjectResponse mapToResponse(Project project) {
        return ProjectResponse.builder()
                .id(project.getId())
                .name(project.getName())
                .description(project.getDescription())
                .workspaceId(project.getWorkspace().getId())
                .createdByName(project.getCreatedBy().getName())
                .status(project.getStatus())
                .visibility(project.getVisibility())
                .createdAt(project.getCreatedAt())
                .build();
    }
}
