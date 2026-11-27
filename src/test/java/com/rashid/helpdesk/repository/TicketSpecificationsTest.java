package com.rashid.helpdesk.repository;

import com.rashid.helpdesk.dto.TicketFilter;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TicketSpecificationsTest {

    private final TicketFilter noFilters = new TicketFilter(null, null, null, null);

    @Test
    void matching_nullCaller_isRejectedInsteadOfBuildingAnUnscopedQuery() {
        assertThatThrownBy(() -> TicketSpecifications.matching(null, noFilters))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("caller");
    }

    @Test
    void visibleById_nullCaller_isRejected() {
        assertThatThrownBy(() -> TicketSpecifications.visibleById(null, UUID.randomUUID()))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("caller");
    }
}