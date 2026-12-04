package com.devcollab.devcollab.service.impl;

import com.devcollab.devcollab.dto.request.CommentRequest;
import com.devcollab.devcollab.dto.request.TaskRequest;
import com.devcollab.devcollab.dto.response.ActivityLogResponse;
import com.devcollab.devcollab.dto.response.CommentResponse;
import com.devcollab.devcollab.dto.response.PagedResponse;
import com.devcollab.devcollab.dto.response.TaskResponse;
import com.devcollab.devcollab.entity.*;
import com.devcollab.devcollab.event.CommentAddedEvent;
import com.devcollab.devcollab.event.TaskAssignedEvent;
import com.devcollab.devcollab.exception.BadRequestException;
import com.devcollab.devcollab.exception.ForbiddenException;
import com.devcollab.devcollab.exception.ResourceNotFoundException;
import com.devcollab.devcollab.repository.*;
import com.devcollab.devcollab.service.TaskService;
import com.devcollab.devcollab.service.WorkspaceAccessService;
import com.devcollab.devcollab.util.SecurityUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class TaskServiceImpl implements TaskService {

    private final TaskRepository taskRepository;
    private final CommentRepository commentRepository;
    private final ActivityLogRepository activityLogRepository;
    private final UserRepository userRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final WorkspaceAccessService workspaceAccessService;
    private final ApplicationEventPublisher eventPublisher;
    private final SecurityUtil securityUtil;

    @Override
    @Transactional
    public TaskResponse createTask(String projectId, TaskRequest request) {
        User currentUser = securityUtil.getCurrentUser();
        Project project = workspaceAccessService.requireWritableProject(projectId, currentUser.getId()).project();

        Task.TaskBuilder builder = Task.builder()
                .title(request.getTitle().trim())
                .description(request.getDescription())
                .project(project)
                .reporter(currentUser)
                .status(request.getStatus() != null ? request.getStatus() : TaskStatus.TODO)
                .priority(request.getPriority() != null ? request.getPriority() : TaskPriority.MEDIUM)
                .dueDate(request.getDueDate());

        User assignee = null;
        if (hasText(request.getAssigneeId())) {
            assignee = resolveWorkspaceAssignee(project.getWorkspace().getId(), request.getAssigneeId());
            builder.assignee(assignee);
        }

        if (hasText(request.getParentTaskId())) {
            Task parentTask = taskRepository.findById(request.getParentTaskId())
                    .orElseThrow(() -> new ResourceNotFoundException("Parent task not found"));
            if (!parentTask.getProject().getId().equals(projectId)) {
                throw new BadRequestException("Parent task must belong to the same project");
            }
            builder.parentTask(parentTask);
        }

        Task saved = taskRepository.save(builder.build());
        logActivity(saved, currentUser, "TASK_CREATED", null, saved.getTitle());

        if (assignee != null && !assignee.getId().equals(currentUser.getId())) {
            eventPublisher.publishEvent(new TaskAssignedEvent(
                    saved.getId(),
                    saved.getTitle(),
                    project.getName(),
                    assignee.getEmail(),
                    assignee.getName(),
                    currentUser.getName()
            ));
        }

        return mapTaskWithSubtasks(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<TaskResponse> getTasks(String projectId, TaskStatus status,
                                                TaskPriority priority, String assigneeId,
                                                String search, Pageable pageable) {
        workspaceAccessService.requireReadableProject(projectId, securityUtil.getCurrentUserId());

        Page<Task> taskPage = taskRepository.findAll(
                TaskSpecification.filterTasks(projectId, status, priority, assigneeId, search),
                pageable);

        List<TaskResponse> mapped = mapTasksWithSubtasks(taskPage.getContent());
        return PagedResponse.from(taskPage, mapped);
    }

    @Override
    @Transactional(readOnly = true)
    public TaskResponse getTask(String projectId, String taskId) {
        workspaceAccessService.requireReadableProject(projectId, securityUtil.getCurrentUserId());
        Task task = requireTaskInProject(projectId, taskId);
        return mapTaskWithSubtasks(task);
    }

    @Override
    @Transactional
    public TaskResponse updateTask(String projectId, String taskId, TaskRequest request) {
        User currentUser = securityUtil.getCurrentUser();
        Project project = workspaceAccessService.requireWritableProject(projectId, currentUser.getId()).project();
        Task task = requireTaskInProject(projectId, taskId);

        if (request.getStatus() != null && request.getStatus() != task.getStatus()) {
            logActivity(task, currentUser, "STATUS_CHANGED",
                    task.getStatus().name(), request.getStatus().name());
            task.setStatus(request.getStatus());
        }

        if (request.getPriority() != null && request.getPriority() != task.getPriority()) {
            logActivity(task, currentUser, "PRIORITY_CHANGED",
                    task.getPriority().name(), request.getPriority().name());
            task.setPriority(request.getPriority());
        }

        User newlyAssigned = null;
        if (hasText(request.getAssigneeId())) {
            String currentAssigneeId = task.getAssignee() != null ? task.getAssignee().getId() : null;
            if (!request.getAssigneeId().equals(currentAssigneeId)) {
                User newAssignee = resolveWorkspaceAssignee(
                        project.getWorkspace().getId(), request.getAssigneeId());
                String oldAssigneeName = task.getAssignee() != null
                        ? task.getAssignee().getName() : "Unassigned";
                logActivity(task, currentUser, "ASSIGNEE_CHANGED",
                        oldAssigneeName, newAssignee.getName());
                task.setAssignee(newAssignee);
                newlyAssigned = newAssignee;
            }
        }

        if (hasText(request.getParentTaskId())) {
            String currentParentId = task.getParentTask() != null ? task.getParentTask().getId() : null;
            if (!request.getParentTaskId().equals(currentParentId)) {
                Task newParent = validateParentTaskForUpdate(task, projectId, request.getParentTaskId());
                task.setParentTask(newParent);
            }
        }

        if (hasText(request.getTitle())) {
            String trimmedTitle = request.getTitle().trim();
            if (!trimmedTitle.equals(task.getTitle())) {
                logActivity(task, currentUser, "TITLE_CHANGED", task.getTitle(), trimmedTitle);
                task.setTitle(trimmedTitle);
            }
        }
        if (request.getDescription() != null) {
            task.setDescription(request.getDescription());
        }
        if (request.getDueDate() != null) {
            task.setDueDate(request.getDueDate());
        }

        Task saved = taskRepository.save(task);
        if (newlyAssigned != null && !newlyAssigned.getId().equals(currentUser.getId())) {
            eventPublisher.publishEvent(new TaskAssignedEvent(
                    saved.getId(),
                    saved.getTitle(),
                    project.getName(),
                    newlyAssigned.getEmail(),
                    newlyAssigned.getName(),
                    currentUser.getName()
            ));
        }

        return mapTaskWithSubtasks(saved);
    }

    @Override
    @Transactional
    public void deleteTask(String projectId, String taskId) {
        workspaceAccessService.requireWritableProject(projectId, securityUtil.getCurrentUserId());
        Task task = requireTaskInProject(projectId, taskId);
        taskRepository.delete(task);
    }

    @Override
    @Transactional
    public CommentResponse addComment(String taskId, CommentRequest request) {
        User currentUser = securityUtil.getCurrentUser();
        Task task = getTaskOrThrow(taskId);
        workspaceAccessService.requireWritableProject(task.getProject().getId(), currentUser.getId());

        Comment comment = Comment.builder()
                .content(request.getContent().trim())
                .task(task)
                .user(currentUser)
                .build();

        Comment saved = commentRepository.save(comment);
        logActivity(task, currentUser, "COMMENT_ADDED", null, saved.getContent());

        notifyCommentParticipants(task, currentUser, saved.getContent());

        return mapCommentToResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CommentResponse> getComments(String taskId) {
        Task task = getTaskOrThrow(taskId);
        workspaceAccessService.requireReadableProject(task.getProject().getId(), securityUtil.getCurrentUserId());

        return commentRepository.findAllByTaskIdOrderByCreatedAtAsc(taskId)
                .stream()
                .map(this::mapCommentToResponse)
                .toList();
    }

    @Override
    @Transactional
    public void deleteComment(String taskId, String commentId) {
        User currentUser = securityUtil.getCurrentUser();
        Task task = getTaskOrThrow(taskId);
        WorkspaceAccessService.ProjectAccess access =
                workspaceAccessService.requireWritableProject(task.getProject().getId(), currentUser.getId());

        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new ResourceNotFoundException("Comment not found"));

        if (!comment.getTask().getId().equals(taskId)) {
            throw new ResourceNotFoundException("Comment not found");
        }

        boolean isAuthor = comment.getUser().getId().equals(currentUser.getId());
        WorkspaceRole role = access.member().getRole();
        boolean isModerator = role == WorkspaceRole.OWNER || role == WorkspaceRole.ADMIN;

        if (!isAuthor && !isModerator) {
            throw new ForbiddenException("You can only delete your own comments");
        }

        commentRepository.delete(comment);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ActivityLogResponse> getActivityLog(String taskId) {
        Task task = getTaskOrThrow(taskId);
        workspaceAccessService.requireReadableProject(task.getProject().getId(), securityUtil.getCurrentUserId());

        return activityLogRepository.findAllByTaskIdOrderByCreatedAtDesc(taskId)
                .stream()
                .map(this::mapActivityToResponse)
                .toList();
    }

    // ── Helper methods ──────────────────────────────────────────

    private void notifyCommentParticipants(Task task, User commenter, String content) {
        String preview = content.length() > 140 ? content.substring(0, 140) + "..." : content;
        Set<String> notifiedIds = new HashSet<>();
        notifiedIds.add(commenter.getId());

        if (task.getAssignee() != null && notifiedIds.add(task.getAssignee().getId())) {
            eventPublisher.publishEvent(new CommentAddedEvent(
                    task.getId(), task.getTitle(), commenter.getName(),
                    task.getAssignee().getEmail(), task.getAssignee().getName(), preview));
        }

        if (task.getReporter() != null && notifiedIds.add(task.getReporter().getId())) {
            eventPublisher.publishEvent(new CommentAddedEvent(
                    task.getId(), task.getTitle(), commenter.getName(),
                    task.getReporter().getEmail(), task.getReporter().getName(), preview));
        }
    }

    private Task getTaskOrThrow(String taskId) {
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
    }

    private Task requireTaskInProject(String projectId, String taskId) {
        Task task = getTaskOrThrow(taskId);
        if (!task.getProject().getId().equals(projectId)) {
            throw new ResourceNotFoundException("Task not found");
        }
        return task;
    }

    private User resolveWorkspaceAssignee(String workspaceId, String assigneeId) {
        User assignee = userRepository.findById(assigneeId)
                .orElseThrow(() -> new ResourceNotFoundException("Assignee not found"));
        if (!workspaceMemberRepository.existsByWorkspaceIdAndUserId(workspaceId, assigneeId)) {
            throw new BadRequestException("Assignee must be a member of the workspace");
        }
        return assignee;
    }

    private Task validateParentTaskForUpdate(Task task, String projectId, String parentTaskId) {
        if (task.getId().equals(parentTaskId)) {
            throw new BadRequestException("A task cannot be its own parent");
        }
        Task parentTask = taskRepository.findById(parentTaskId)
                .orElseThrow(() -> new ResourceNotFoundException("Parent task not found"));
        if (!parentTask.getProject().getId().equals(projectId)) {
            throw new BadRequestException("Parent task must belong to the same project");
        }
        Task cursor = parentTask;
        Set<String> seen = new HashSet<>();
        while (cursor != null) {
            if (cursor.getId().equals(task.getId()) || !seen.add(cursor.getId())) {
                throw new BadRequestException("Circular task hierarchy is not allowed");
            }
            cursor = cursor.getParentTask();
        }
        return parentTask;
    }

    private void logActivity(Task task, User user, String action,
                             String oldValue, String newValue) {
        ActivityLog log = ActivityLog.builder()
                .task(task)
                .user(user)
                .action(action)
                .oldValue(oldValue)
                .newValue(newValue)
                .build();
        activityLogRepository.save(log);
    }

    private TaskResponse mapTaskWithSubtasks(Task task) {
        return mapTasksWithSubtasks(List.of(task)).getFirst();
    }

    private List<TaskResponse> mapTasksWithSubtasks(List<Task> roots) {
        if (roots.isEmpty()) {
            return List.of();
        }

        Map<String, List<Task>> subtasksByParent = new HashMap<>();
        Set<String> loadedParentIds = new HashSet<>();
        List<String> frontier = roots.stream().map(Task::getId).toList();

        while (!frontier.isEmpty()) {
            List<String> toFetch = frontier.stream()
                    .filter(loadedParentIds::add)
                    .toList();
            if (toFetch.isEmpty()) {
                break;
            }
            List<Task> children = taskRepository.findAllByParentTaskIdIn(toFetch);
            if (children.isEmpty()) {
                break;
            }
            children.forEach(child -> subtasksByParent
                    .computeIfAbsent(child.getParentTask().getId(), k -> new ArrayList<>())
                    .add(child));
            frontier = children.stream().map(Task::getId).toList();
        }

        return roots.stream()
                .map(root -> buildTaskResponse(root, subtasksByParent, new HashSet<>()))
                .toList();
    }

    private TaskResponse buildTaskResponse(Task task,
                                           Map<String, List<Task>> subtasksByParent,
                                           Set<String> visiting) {
        List<TaskResponse> subtasks = List.of();
        if (visiting.add(task.getId())) {
            subtasks = subtasksByParent.getOrDefault(task.getId(), List.of())
                    .stream()
                    .map(child -> buildTaskResponse(child, subtasksByParent, visiting))
                    .toList();
            visiting.remove(task.getId());
        }

        return TaskResponse.builder()
                .id(task.getId())
                .title(task.getTitle())
                .description(task.getDescription())
                .projectId(task.getProject().getId())
                .reporterId(task.getReporter().getId())
                .reporterName(task.getReporter().getName())
                .assigneeId(task.getAssignee() != null ? task.getAssignee().getId() : null)
                .assigneeName(task.getAssignee() != null ? task.getAssignee().getName() : null)
                .status(task.getStatus())
                .priority(task.getPriority())
                .dueDate(task.getDueDate())
                .parentTaskId(task.getParentTask() != null ? task.getParentTask().getId() : null)
                .subtasks(subtasks)
                .createdAt(task.getCreatedAt())
                .updatedAt(task.getUpdatedAt())
                .build();
    }

    private CommentResponse mapCommentToResponse(Comment comment) {
        return CommentResponse.builder()
                .id(comment.getId())
                .content(comment.getContent())
                .userId(comment.getUser().getId())
                .userName(comment.getUser().getName())
                .createdAt(comment.getCreatedAt())
                .build();
    }

    private ActivityLogResponse mapActivityToResponse(ActivityLog log) {
        return ActivityLogResponse.builder()
                .id(log.getId())
                .action(log.getAction())
                .oldValue(log.getOldValue())
                .newValue(log.getNewValue())
                .userId(log.getUser().getId())
                .userName(log.getUser().getName())
                .createdAt(log.getCreatedAt())
                .build();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
