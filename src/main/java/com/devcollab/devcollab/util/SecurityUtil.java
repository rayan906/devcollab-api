package com.devcollab.devcollab.util;

import com.devcollab.devcollab.entity.User;
import com.devcollab.devcollab.exception.UnauthorizedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class SecurityUtil {

    public User getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            throw new UnauthorizedException("Authentication required");
        }
        return user;
    }

    public String getCurrentUserId() {
        return getCurrentUser().getId();
    }
}
