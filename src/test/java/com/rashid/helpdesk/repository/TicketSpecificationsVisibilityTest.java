package com.rashid.helpdesk.repository;

import com.rashid.helpdesk.common.Caller;
import com.rashid.helpdesk.dto.TicketFilter;
import com.rashid.helpdesk.entity.Ticket;
import com.rashid.helpdesk.enums.Role;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Root;
import org.mockito.Answers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TicketSpecificationsVisibilityTest {

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private Root<Ticket> root;

    
    @Mock
    private CriteriaQuery<?> query;

    @Mock
    private CriteriaBuilder cb;

    private final UUID tenantId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final TicketFilter noFilters = new TicketFilter(null, null, null, null);

    @Test
    void matching_customer_isRestrictedToTenantAndOwnTickets() {
        Caller customer = new Caller(tenantId, userId, Role.CUSTOMER);

        TicketSpecifications.matching(customer, noFilters).toPredicate(root, query, cb);

        verify(cb).equal(any(Expression.class), eq(tenantId));
        verify(cb).equal(any(Expression.class), eq(userId));
    }

    @Test
    void matching_agent_isRestrictedToTenantOnly() {
        Caller agent = new Caller(tenantId, userId, Role.AGENT);

        TicketSpecifications.matching(agent, noFilters).toPredicate(root, query, cb);

        verify(cb).equal(any(Expression.class), eq(tenantId));
        verify(cb, never()).equal(any(Expression.class), eq(userId));
    }

    @Test
    void matching_admin_isRestrictedToTenantOnly() {
        Caller admin = new Caller(tenantId, userId, Role.ADMIN);

        TicketSpecifications.matching(admin, noFilters).toPredicate(root, query, cb);

        verify(cb).equal(any(Expression.class), eq(tenantId));
        verify(cb, never()).equal(any(Expression.class), eq(userId));
    }

    @Test
    void visibleById_customer_addsTenantOwnerAndIdConditions() {
        UUID ticketId = UUID.randomUUID();
        Caller customer = new Caller(tenantId, userId, Role.CUSTOMER);

        TicketSpecifications.visibleById(customer, ticketId).toPredicate(root, query, cb);

        verify(cb).equal(any(Expression.class), eq(tenantId));
        verify(cb).equal(any(Expression.class), eq(userId));
        verify(cb).equal(any(Expression.class), eq(ticketId));
    }
}