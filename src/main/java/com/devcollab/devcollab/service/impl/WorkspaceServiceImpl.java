package com.devcollab.devcollab.service.impl;

import com.devcollab.devcollab.dto.request.InviteMemberRequest;
import com.devcollab.devcollab.dto.request.WorkspaceRequest;
import com.devcollab.devcollab.dto.response.WorkspaceMemberResponse;
import com.devcollab.devcollab.dto.response.WorkspaceResponse;
import com.devcollab.devcollab.entity.*;
import com.devcollab.devcollab.event.WorkspaceMemberInvitedEvent;
import com.devcollab.devcollab.exception.BadRequestException;
import com.devcollab.devcollab.exception.ConflictException;
import com.devcollab.devcollab.exception.ForbiddenException;
import com.devcollab.devcollab.exception.ResourceNotFoundException;
import com.devcollab.devcollab.repository.*;
import com.devcollab.devcollab.service.WorkspaceAccessService;
import com.devcollab.devcollab.service.WorkspaceCacheService;
import com.devcollab.devcollab.service.WorkspaceService;
import com.devcollab.devcollab.util.SecurityUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WorkspaceServiceImpl implements WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final UserRepository userRepository;
    private final WorkspaceAccessService workspaceAccessService;
    private final WorkspaceCacheService workspaceCacheService;
    private final ApplicationEventPublisher eventPublisher;
    private final SecurityUtil securityUtil;

    @Override
    @Transactional
    public WorkspaceResponse createWorkspace(WorkspaceRequest request) {
        User currentUser = securityUtil.getCurrentUser();

        Workspace workspace = Workspace.builder()
                .name(request.getName().trim())
                .description(request.getDescription())
                .owner(currentUser)
                .build();

        Workspace saved = workspaceRepository.save(workspace);

        WorkspaceMember ownerMember = WorkspaceMember.builder()
                .workspace(saved)
                .user(currentUser)
                .role(WorkspaceRole.OWNER)
                .build();
        WorkspaceMember savedOwner = workspaceMemberRepository.save(ownerMember);

        return workspaceCacheService.toWorkspaceResponse(saved, List.of(savedOwner));
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkspaceResponse> getMyWorkspaces() {
        String userId = securityUtil.getCurrentUserId();
        List<Workspace> workspaces = workspaceRepository.findAllByMemberUserId(userId);
        if (workspaces.isEmpty()) {
            return List.of();
        }

        List<String> workspaceIds = workspaces.stream().map(Workspace::getId).toList();
        Map<String, List<WorkspaceMember>> membersByWorkspace = workspaceMemberRepository
                .findAllByWorkspaceIdIn(workspaceIds)
                .stream()
                .collect(Collectors.groupingBy(m -> m.getWorkspace().getId()));

        return workspaces.stream()
                .map(ws -> workspaceCacheService.toWorkspaceResponse(
                        ws, membersByWorkspace.getOrDefault(ws.getId(), List.of())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public WorkspaceResponse getWorkspace(String workspaceId) {
        workspaceAccessService.requireMember(workspaceId, securityUtil.getCurrentUserId());
        return workspaceCacheService.getWorkspaceResponse(workspaceId);
    }

    @Override
    @Transactional
    public WorkspaceResponse updateWorkspace(String workspaceId, WorkspaceRequest request) {
        String currentUserId = securityUtil.getCurrentUserId();
        workspaceAccessService.requireAdminOrOwner(workspaceId, currentUserId);
        Workspace workspace = workspaceAccessService.requireWorkspace(workspaceId);

        workspace.setName(request.getName().trim());
        workspace.setDescription(request.getDescription());

        Workspace saved = workspaceRepository.save(workspace);
        workspaceCacheService.evictWorkspaceCaches(workspaceId);

        List<WorkspaceMember> members = workspaceMemberRepository.findAllByWorkspaceId(workspaceId);
        return workspaceCacheService.toWorkspaceResponse(saved, members);
    }

    @Override
    @Transactional
    public void deleteWorkspace(String workspaceId) {
        String currentUserId = securityUtil.getCurrentUserId();
        workspaceAccessService.requireOwner(workspaceId, currentUserId);
        Workspace workspace = workspaceAccessService.requireWorkspace(workspaceId);
        workspaceRepository.delete(workspace);
        workspaceCacheService.evictWorkspaceCaches(workspaceId);
    }

    @Override
    @Transactional
    public WorkspaceMemberResponse inviteMember(String workspaceId, InviteMemberRequest request) {
        User currentUser = securityUtil.getCurrentUser();
        workspaceAccessService.requireAdminOrOwner(workspaceId, currentUser.getId());

        if (request.getRole() == WorkspaceRole.OWNER) {
            throw new BadRequestException("Cannot assign OWNER role to invited members");
        }

        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        User invitedUser = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + normalizedEmail));

        if (workspaceMemberRepository.existsByWorkspaceIdAndUserId(workspaceId, invitedUser.getId())) {
            throw new ConflictException("User is already a member of this workspace");
        }

        Workspace workspace = workspaceAccessService.requireWorkspace(workspaceId);

        WorkspaceMember member = WorkspaceMember.builder()
                .workspace(workspace)
                .user(invitedUser)
                .role(request.getRole())
                .build();

        WorkspaceMember saved = workspaceMemberRepository.save(member);
        workspaceCacheService.evictWorkspaceCaches(workspaceId);

        eventPublisher.publishEvent(new WorkspaceMemberInvitedEvent(
                workspace.getId(),
                workspace.getName(),
                invitedUser.getEmail(),
                invitedUser.getName(),
                saved.getRole(),
                currentUser.getName()
        ));

        return workspaceCacheService.toMemberResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkspaceMemberResponse> getMembers(String workspaceId) {
        workspaceAccessService.requireMember(workspaceId, securityUtil.getCurrentUserId());
        return workspaceCacheService.getMembersResponse(workspaceId);
    }

    @Override
    @Transactional
    public void removeMember(String workspaceId, String userId) {
        String currentUserId = securityUtil.getCurrentUserId();
        WorkspaceMember actor = workspaceAccessService.requireAdminOrOwner(workspaceId, currentUserId);

        if (currentUserId.equals(userId)) {
            throw new BadRequestException("You cannot remove yourself from the workspace");
        }

        WorkspaceMember target = workspaceMemberRepository
                .findByWorkspaceIdAndUserId(workspaceId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));

        if (target.getRole() == WorkspaceRole.OWNER) {
            throw new ForbiddenException("Cannot remove the workspace owner");
        }

        if (target.getRole() == WorkspaceRole.ADMIN && actor.getRole() != WorkspaceRole.OWNER) {
            throw new ForbiddenException("Only the workspace owner can remove an admin");
        }

        workspaceMemberRepository.delete(target);
        workspaceCacheService.evictWorkspaceCaches(workspaceId);
    }
}
