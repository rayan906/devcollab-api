package com.devcollab.devcollab.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;

    @Value("${app.notifications.mail-enabled:false}")
    private boolean mailEnabled;

    @Value("${app.notifications.from:noreply@devcollab.app}")
    private String fromAddress;

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTaskAssigned(TaskAssignedEvent event) {
        String subject = "[DevCollab] Assigned to task: " + event.taskTitle();
        String body = String.format(
                "Hi %s,%n%n%s assigned you to task \"%s\" in project \"%s\".%n%nTask ID: %s",
                event.assigneeName(), event.assignedByName(), event.taskTitle(),
                event.projectName(), event.taskId());
        dispatchEmail(event.assigneeEmail(), subject, body);
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMemberInvited(WorkspaceMemberInvitedEvent event) {
        String subject = "[DevCollab] Added to workspace: " + event.workspaceName();
        String body = String.format(
                "Hi %s,%n%n%s added you to workspace \"%s\" with role %s.",
                event.invitedName(), event.invitedByName(), event.workspaceName(), event.role());
        dispatchEmail(event.invitedEmail(), subject, body);
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCommentAdded(CommentAddedEvent event) {
        String subject = "[DevCollab] New comment on: " + event.taskTitle();
        String body = String.format(
                "Hi %s,%n%n%s commented on \"%s\":%n\"%s\"",
                event.recipientName(), event.commenterName(), event.taskTitle(), event.commentPreview());
        dispatchEmail(event.recipientEmail(), subject, body);
    }

    private void dispatchEmail(String to, String subject, String body) {
        if (!mailEnabled) {
            log.info("Async notification queued [to={}, subject={}]", to, subject);
            return;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("Mail enabled but JavaMailSender bean is unavailable [to={}, subject={}]", to, subject);
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);
            log.info("Async notification email sent [to={}, subject={}]", to, subject);
        } catch (Exception ex) {
            log.error("Failed to send async notification email [to={}, subject={}]", to, subject, ex);
        }
    }
}
