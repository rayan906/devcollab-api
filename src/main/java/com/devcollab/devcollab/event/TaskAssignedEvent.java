package com.devcollab.devcollab.event;

public record TaskAssignedEvent(
        String taskId,
        String taskTitle,
        String projectName,
        String assigneeEmail,
        String assigneeName,
        String assignedByName
) {}
