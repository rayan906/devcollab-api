package com.devcollab.devcollab.event;

import com.devcollab.devcollab.entity.WorkspaceRole;

public record WorkspaceMemberInvitedEvent(
        String workspaceId,
        String workspaceName,
        String invitedEmail,
        String invitedName,
        WorkspaceRole role,
        String invitedByName
) {}
