package com.rashid.helpdesk.common;

import com.rashid.helpdesk.enums.Role;

import java.util.Objects;
import java.util.UUID;

/** Who is making the request: the tenant, the user, and the user's role. */
public record Caller(UUID tenantId, UUID userId, Role role) {

    public Caller {
        Objects.requireNonNull(tenantId, "tenantId is required");
        Objects.requireNonNull(userId, "userId is required");
        Objects.requireNonNull(role, "role is required");
    }

    public boolean isCustomer() {
        return role == Role.CUSTOMER;
    }
}