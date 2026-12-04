package com.devcollab.devcollab.service;

import com.devcollab.devcollab.config.CacheConfig;
import com.devcollab.devcollab.dto.response.WorkspaceMemberResponse;
import com.devcollab.devcollab.dto.response.WorkspaceResponse;
import com.devcollab.devcollab.entity.Workspace;
import com.devcollab.devcollab.entity.WorkspaceMember;
import com.devcollab.devcollab.exception.ResourceNotFoundException;
import com.devcollab.devcollab.repository.WorkspaceMemberRepository;
import com.devcollab.devcollab.repository.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Dedicated read-through cache service for workspace metadata and member lists.
 * Callers must verify membership/RBAC before invoking cached reads.
 */
@Service
@RequiredArgsConstructor
public class WorkspaceCacheService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.WORKSPACES_CACHE, key = "#workspaceId")
    public WorkspaceResponse getWorkspaceResponse(String workspaceId) {
        Workspace workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
        List<WorkspaceMember> members = workspaceMemberRepository.findAllByWorkspaceId(workspaceId);
        return toWorkspaceResponse(workspace, members);
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.WORKSPACE_MEMBERS_CACHE, key = "#workspaceId")
    public List<WorkspaceMemberResponse> getMembersResponse(String workspaceId) {
        return workspaceMemberRepository.findAllByWorkspaceId(workspaceId)
                .stream()
                .map(this::toMemberResponse)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.WORKSPACES_CACHE, key = "#workspaceId"),
            @CacheEvict(cacheNames = CacheConfig.WORKSPACE_MEMBERS_CACHE, key = "#workspaceId")
    })
    public void evictWorkspaceCaches(String workspaceId) {
        // Evicted declaratively via @Caching
    }

    public WorkspaceResponse toWorkspaceResponse(Workspace workspace, List<WorkspaceMember> memberEntities) {
        ArrayList<WorkspaceMemberResponse> members = memberEntities.stream()
                .map(this::toMemberResponse)
                .collect(Collectors.toCollection(ArrayList::new));

        return WorkspaceResponse.builder()
                .id(workspace.getId())
                .name(workspace.getName())
                .description(workspace.getDescription())
                .ownerId(workspace.getOwner().getId())
                .ownerName(workspace.getOwner().getName())
                .members(members)
                .createdAt(workspace.getCreatedAt())
                .build();
    }

    public WorkspaceMemberResponse toMemberResponse(WorkspaceMember member) {
        return WorkspaceMemberResponse.builder()
                .userId(member.getUser().getId())
                .name(member.getUser().getName())
                .email(member.getUser().getEmail())
                .role(member.getRole())
                .joinedAt(member.getJoinedAt())
                .build();
    }
}
