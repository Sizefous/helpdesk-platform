package com.rashid.helpdesk.security;

import com.rashid.helpdesk.common.Caller;
import com.rashid.helpdesk.enums.Role;

import java.util.UUID;

public record AuthenticatedUser(
        UUID userId,
        UUID tenantId,
        String email,
        Role role
) {

    public Caller toCaller() {
        return new Caller(tenantId, userId, role);
    }
}