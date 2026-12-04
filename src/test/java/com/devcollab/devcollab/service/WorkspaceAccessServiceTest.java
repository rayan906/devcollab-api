package com.devcollab.devcollab.service;

import com.devcollab.devcollab.entity.*;
import com.devcollab.devcollab.exception.ForbiddenException;
import com.devcollab.devcollab.exception.ResourceNotFoundException;
import com.devcollab.devcollab.repository.ProjectRepository;
import com.devcollab.devcollab.repository.WorkspaceMemberRepository;
import com.devcollab.devcollab.repository.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkspaceAccessServiceTest {

    @Mock
    private WorkspaceRepository workspaceRepository;
    @Mock
    private WorkspaceMemberRepository workspaceMemberRepository;
    @Mock
    private ProjectRepository projectRepository;

    @InjectMocks
    private WorkspaceAccessService accessService;

    private Workspace workspace;
    private User creator;

    @BeforeEach
    void setUp() {
        creator = User.builder().id("creator-1").name("Creator").email("c@example.com").build();
        workspace = Workspace.builder().id("ws-1").name("Core").owner(creator).build();
    }

    @Test
    void requireWriteAccessBlocksViewer() {
        WorkspaceMember viewer = WorkspaceMember.builder()
                .workspace(workspace)
                .user(User.builder().id("viewer-1").build())
                .role(WorkspaceRole.VIEWER)
                .build();

        when(workspaceRepository.findById("ws-1")).thenReturn(Optional.of(workspace));
        when(workspaceMemberRepository.findByWorkspaceIdAndUserId("ws-1", "viewer-1"))
                .thenReturn(Optional.of(viewer));

        assertThrows(ForbiddenException.class, () -> accessService.requireWriteAccess("ws-1", "viewer-1"));
    }

    @Test
    void requireProjectInWorkspaceRejectsCrossTenantProject() {
        Workspace otherWorkspace = Workspace.builder().id("ws-2").name("Other").owner(creator).build();
        Project projectInOther = Project.builder()
                .id("proj-2")
                .name("Secret")
                .workspace(otherWorkspace)
                .createdBy(creator)
                .build();

        when(projectRepository.findById("proj-2")).thenReturn(Optional.of(projectInOther));

        assertThrows(ResourceNotFoundException.class,
                () -> accessService.requireProjectInWorkspace("ws-1", "proj-2"));
    }

    @Test
    void privateProjectBlocksRegularMemberWhoDidNotCreateIt() {
        Project privateProject = Project.builder()
                .id("proj-priv")
                .name("Private")
                .workspace(workspace)
                .createdBy(creator)
                .visibility(ProjectVisibility.PRIVATE)
                .build();
        WorkspaceMember member = WorkspaceMember.builder()
                .workspace(workspace)
                .user(User.builder().id("member-2").build())
                .role(WorkspaceRole.MEMBER)
                .build();

        when(projectRepository.findById("proj-priv")).thenReturn(Optional.of(privateProject));
        when(workspaceRepository.findById("ws-1")).thenReturn(Optional.of(workspace));
        when(workspaceMemberRepository.findByWorkspaceIdAndUserId("ws-1", "member-2"))
                .thenReturn(Optional.of(member));

        assertThrows(ForbiddenException.class,
                () -> accessService.requireReadableProject("proj-priv", "member-2"));
    }
}
