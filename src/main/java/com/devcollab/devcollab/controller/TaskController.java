package com.devcollab.devcollab.controller;

import com.devcollab.devcollab.dto.request.CommentRequest;
import com.devcollab.devcollab.dto.request.TaskRequest;
import com.devcollab.devcollab.dto.response.*;
import com.devcollab.devcollab.entity.TaskPriority;
import com.devcollab.devcollab.entity.TaskStatus;
import com.devcollab.devcollab.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@Tag(name = "Tasks, Comments & Activity", description = "Task lifecycle, subtasks, dynamic filtering, comments, and audit logs")
public class TaskController {

    private final TaskService taskService;

    @Operation(summary = "Create a task or subtask in a project")
    @PostMapping("/api/projects/{projectId}/tasks")
    public ResponseEntity<ApiResponse<TaskResponse>> createTask(
            @PathVariable String projectId,
            @Valid @RequestBody TaskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Task created",
                        taskService.createTask(projectId, request)));
    }

    @Operation(summary = "List top-level tasks with dynamic filtering and pagination")
    @GetMapping("/api/projects/{projectId}/tasks")
    public ResponseEntity<ApiResponse<PagedResponse<TaskResponse>>> getTasks(
            @PathVariable String projectId,
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) TaskPriority priority,
            @RequestParam(required = false) String assigneeId,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success("Tasks fetched",
                taskService.getTasks(projectId, status, priority, assigneeId, search, pageable)));
    }

    @Operation(summary = "Get a single task by ID")
    @GetMapping("/api/projects/{projectId}/tasks/{taskId}")
    public ResponseEntity<ApiResponse<TaskResponse>> getTask(
            @PathVariable String projectId,
            @PathVariable String taskId) {
        return ResponseEntity.ok(ApiResponse.success("Task fetched",
                taskService.getTask(projectId, taskId)));
    }

    @Operation(summary = "Update task fields and record activity audit logs")
    @PutMapping("/api/projects/{projectId}/tasks/{taskId}")
    public ResponseEntity<ApiResponse<TaskResponse>> updateTask(
            @PathVariable String projectId,
            @PathVariable String taskId,
            @Valid @RequestBody TaskRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Task updated",
                taskService.updateTask(projectId, taskId, request)));
    }

    @Operation(summary = "Delete a task")
    @DeleteMapping("/api/projects/{projectId}/tasks/{taskId}")
    public ResponseEntity<ApiResponse<Void>> deleteTask(
            @PathVariable String projectId,
            @PathVariable String taskId) {
        taskService.deleteTask(projectId, taskId);
        return ResponseEntity.ok(ApiResponse.success("Task deleted", null));
    }

    @Operation(summary = "Add a comment to a task")
    @PostMapping("/api/tasks/{taskId}/comments")
    public ResponseEntity<ApiResponse<CommentResponse>> addComment(
            @PathVariable String taskId,
            @Valid @RequestBody CommentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Comment added",
                        taskService.addComment(taskId, request)));
    }

    @Operation(summary = "List comments on a task")
    @GetMapping("/api/tasks/{taskId}/comments")
    public ResponseEntity<ApiResponse<List<CommentResponse>>> getComments(
            @PathVariable String taskId) {
        return ResponseEntity.ok(ApiResponse.success("Comments fetched",
                taskService.getComments(taskId)));
    }

    @Operation(summary = "Delete a comment (author, workspace admin, or owner)")
    @DeleteMapping("/api/tasks/{taskId}/comments/{commentId}")
    public ResponseEntity<ApiResponse<Void>> deleteComment(
            @PathVariable String taskId,
            @PathVariable String commentId) {
        taskService.deleteComment(taskId, commentId);
        return ResponseEntity.ok(ApiResponse.success("Comment deleted", null));
    }

    @Operation(summary = "Get immutable activity audit log for a task")
    @GetMapping("/api/tasks/{taskId}/activity")
    public ResponseEntity<ApiResponse<List<ActivityLogResponse>>> getActivityLog(
            @PathVariable String taskId) {
        return ResponseEntity.ok(ApiResponse.success("Activity fetched",
                taskService.getActivityLog(taskId)));
    }
}
