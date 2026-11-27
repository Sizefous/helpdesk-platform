package com.rashid.helpdesk.common;

import com.rashid.helpdesk.enums.Role;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CallerTest {

    @Test
    void isCustomer_trueOnlyForCustomerRole() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        assertThat(new Caller(tenantId, userId, Role.CUSTOMER).isCustomer()).isTrue();
        assertThat(new Caller(tenantId, userId, Role.AGENT).isCustomer()).isFalse();
        assertThat(new Caller(tenantId, userId, Role.ADMIN).isCustomer()).isFalse();
    }

    @Test
    void constructor_missingTenant_isRejected() {
        assertThatThrownBy(() -> new Caller(null, UUID.randomUUID(), Role.AGENT))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("tenantId");
    }

    @Test
    void constructor_missingUserOrRole_isRejected() {
        assertThatThrownBy(() -> new Caller(UUID.randomUUID(), null, Role.AGENT))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("userId");
        assertThatThrownBy(() -> new Caller(UUID.randomUUID(), UUID.randomUUID(), null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("role");
    }
}