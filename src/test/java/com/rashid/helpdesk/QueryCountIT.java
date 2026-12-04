package com.rashid.helpdesk;

import com.fasterxml.jackson.databind.JsonNode;
import com.rashid.helpdesk.enums.Role;
import com.rashid.helpdesk.enums.TicketPriority;
import com.rashid.helpdesk.support.AbstractIntegrationTest;
import com.rashid.helpdesk.support.TestApi;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class QueryCountIT extends AbstractIntegrationTest {

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Statistics statistics;

    @BeforeEach
    void enableStatistics() {
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
    }

    @Test
    void ticketList_doesNotRunExtraQueriesPerTicket() {
        TestApi.Tenant tenant = api.registerTenant();
        List<TestApi.Member> agents = createMembers(tenant, Role.AGENT, 4);
        List<TestApi.Member> customers = createMembers(tenant, Role.CUSTOMER, 8);

        // Eight tickets with eight different creators, six of them assigned across four agents.
        // One shared creator would hide the problem: Hibernate loads a user once and reuses it.
        List<TestApi.Ticket> tickets = new ArrayList<>();
        for (int i = 0; i < customers.size(); i++) {
            tickets.add(api.createTicket(customers.get(i).token(), "Ticket " + i, TicketPriority.MEDIUM));
        }
        for (int i = 0; i < 6; i++) {
            assign(tenant, tickets.get(i), agents.get(i % agents.size()));
        }

        // 3 rows on the first page and 8 on a page that holds everything.
        long smallPage = statementsFor(tenant.adminToken(), "/api/tickets?size=3");
        long fullPage = statementsFor(tenant.adminToken(), "/api/tickets?size=8");

        // One query for the page and one count. Without the entity graph this was 8 and 14 here.
        assertThat(smallPage).isLessThanOrEqualTo(2);
        assertThat(fullPage).isLessThanOrEqualTo(2);
        // The property that defines N+1: the count must not grow with the number of rows.
        assertThat(fullPage).isEqualTo(smallPage);
    }

    @Test
    void commentList_doesNotRunExtraQueriesPerAuthor() {
        TestApi.Tenant tenant = api.registerTenant();
        TestApi.Member customer = api.createMember(tenant, Role.CUSTOMER);
        TestApi.Ticket ticket = api.createTicket(customer.token(), "Busy thread", TicketPriority.URGENT);

        for (TestApi.Member agent : createMembers(tenant, Role.AGENT, 6)) {
            ResponseEntity<JsonNode> comment = api.send(HttpMethod.POST, agent.token(),
                    "/api/tickets/" + ticket.id() + "/comments", Map.of("body", "Comment", "internal", false));
            assertThat(comment.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }
        String uri = "/api/tickets/" + ticket.id() + "/comments";
        assertThat(api.get(tenant.adminToken(), uri).getBody().size()).isEqualTo(6);

        // The ticket lookup plus one comments query that joins the authors. Without the graph: 8.
        assertThat(statementsFor(tenant.adminToken(), uri)).isLessThanOrEqualTo(2);
    }

    // ---- helpers ----

    private long statementsFor(String token, String uri) {
        api.get(token, uri); // warm-up, so one-time initialization is not counted
        statistics.clear();
        ResponseEntity<JsonNode> response = api.get(token, uri);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return statistics.getPrepareStatementCount();
    }

    private List<TestApi.Member> createMembers(TestApi.Tenant tenant, Role role, int count) {
        List<TestApi.Member> members = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            members.add(api.createMember(tenant, role));
        }
        return members;
    }

    private void assign(TestApi.Tenant tenant, TestApi.Ticket ticket, TestApi.Member agent) {
        ResponseEntity<JsonNode> response = api.send(HttpMethod.PATCH, tenant.adminToken(),
                "/api/tickets/" + ticket.id() + "/assign",
                Map.of("agentUserId", agent.id().toString(), "version", ticket.version()));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}