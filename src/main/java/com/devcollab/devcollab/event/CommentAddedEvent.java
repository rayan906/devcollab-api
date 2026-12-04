package com.devcollab.devcollab.event;

public record CommentAddedEvent(
        String taskId,
        String taskTitle,
        String commenterName,
        String recipientEmail,
        String recipientName,
        String commentPreview
) {}
