package com.devcollab.devcollab.service.impl;

import com.devcollab.devcollab.dto.request.TaskRequest;
import com.devcollab.devcollab.entity.*;
import com.devcollab.devcollab.exception.BadRequestException;
import com.devcollab.devcollab.exception.ForbiddenException;
import com.devcollab.devcollab.exception.ResourceNotFoundException;
import com.devcollab.devcollab.repository.*;
import com.devcollab.devcollab.service.WorkspaceAccessService;
import com.devcollab.devcollab.util.SecurityUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskServiceImplTest {

    @Mock
    private TaskRepository taskRepository;
    @Mock
    private CommentRepository commentRepository;
    @Mock
    private ActivityLogRepository activityLogRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private WorkspaceMemberRepository workspaceMemberRepository;
    @Mock
    private WorkspaceAccessService workspaceAccessService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private SecurityUtil securityUtil;

    @InjectMocks
    private TaskServiceImpl taskService;

    private User currentUser;
    private Workspace workspace;
    private Project project;

    @BeforeEach
    void setUp() {
        currentUser = User.builder().id("user-1").name("Rayan").email("r@example.com").build();
        workspace = Workspace.builder().id("ws-1").name("WS").owner(currentUser).build();
        project = Project.builder().id("proj-1").name("P1").workspace(workspace).createdBy(currentUser).build();
    }

    @Test
    void createTaskRejectsAssigneeOutsideWorkspace() {
        TaskRequest request = new TaskRequest();
        request.setTitle("Fix bug");
        request.setAssigneeId("outsider-1");

        User outsider = User.builder().id("outsider-1").name("Outsider").build();
        WorkspaceMember member = WorkspaceMember.builder().workspace(workspace).user(currentUser).role(WorkspaceRole.MEMBER).build();

        when(securityUtil.getCurrentUser()).thenReturn(currentUser);
        when(workspaceAccessService.requireWritableProject("proj-1", "user-1"))
                .thenReturn(new WorkspaceAccessService.ProjectAccess(project, member));
        when(userRepository.findById("outsider-1")).thenReturn(Optional.of(outsider));
        when(workspaceMemberRepository.existsByWorkspaceIdAndUserId("ws-1", "outsider-1")).thenReturn(false);

        assertThrows(BadRequestException.class, () -> taskService.createTask("proj-1", request));
    }

    @Test
    void getTaskRejectsTaskFromDifferentProject() {
        Project otherProject = Project.builder().id("proj-2").name("P2").workspace(workspace).createdBy(currentUser).build();
        Task taskInOther = Task.builder().id("task-2").title("Other").project(otherProject).reporter(currentUser).build();

        when(securityUtil.getCurrentUserId()).thenReturn("user-1");
        when(workspaceAccessService.requireReadableProject("proj-1", "user-1")).thenReturn(project);
        when(taskRepository.findById("task-2")).thenReturn(Optional.of(taskInOther));

        assertThrows(ResourceNotFoundException.class, () -> taskService.getTask("proj-1", "task-2"));
    }

    @Test
    void deleteCommentBlocksNonAuthorRegularMember() {
        User author = User.builder().id("user-2").name("Author").build();
        Task task = Task.builder().id("task-1").title("T1").project(project).reporter(author).build();
        Comment comment = Comment.builder().id("c-1").content("hello").task(task).user(author).build();
        WorkspaceMember regularMember = WorkspaceMember.builder()
                .workspace(workspace)
                .user(currentUser)
                .role(WorkspaceRole.MEMBER)
                .build();

        when(securityUtil.getCurrentUser()).thenReturn(currentUser);
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(workspaceAccessService.requireWritableProject("proj-1", "user-1"))
                .thenReturn(new WorkspaceAccessService.ProjectAccess(project, regularMember));
        when(commentRepository.findById("c-1")).thenReturn(Optional.of(comment));

        assertThrows(ForbiddenException.class, () -> taskService.deleteComment("task-1", "c-1"));
    }
}
