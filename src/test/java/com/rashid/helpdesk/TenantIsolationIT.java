package com.rashid.helpdesk;

import com.fasterxml.jackson.databind.JsonNode;
import com.rashid.helpdesk.enums.Role;
import com.rashid.helpdesk.enums.TicketPriority;
import com.rashid.helpdesk.support.AbstractIntegrationTest;
import com.rashid.helpdesk.support.TestApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TenantIsolationIT extends AbstractIntegrationTest {

    private TestApi.Tenant tenantA;
    private TestApi.Tenant tenantB;
    private TestApi.Ticket ticketA;
    private TestApi.Ticket ticketB;

    @BeforeEach
    void createTwoTenantsWithOneTicketEach() {
        tenantA = api.registerTenant();
        tenantB = api.registerTenant();
        ticketA = api.createTicket(tenantA.adminToken(), "Alpha printer is broken", TicketPriority.HIGH);
        ticketB = api.createTicket(tenantB.adminToken(), "Beta invoice is missing", TicketPriority.HIGH);
    }

    // ---- reading ----

    @Test
    void list_returnsOnlyTheCallersTenantTickets() {
        JsonNode listA = api.get(tenantA.adminToken(), "/api/tickets").getBody();
        JsonNode listB = api.get(tenantB.adminToken(), "/api/tickets").getBody();

        assertThat(listA.get("totalElements").asInt()).isEqualTo(1);
        assertThat(listA.get("content").get(0).get("id").asText()).isEqualTo(ticketA.id().toString());
        assertThat(listB.get("totalElements").asInt()).isEqualTo(1);
        assertThat(listB.get("content").get(0).get("id").asText()).isEqualTo(ticketB.id().toString());
    }

    @Test
    void search_keywordFromAnotherTenantsTicket_returnsNothing() {
        JsonNode other = api.get(tenantA.adminToken(), "/api/tickets?q=Beta").getBody();
        JsonNode own = api.get(tenantA.adminToken(), "/api/tickets?q=Alpha").getBody();

        assertThat(other.get("totalElements").asInt()).isZero();
        // sanity check: the same search does find the tenant's own ticket
        assertThat(own.get("totalElements").asInt()).isEqualTo(1);
    }

    @Test
    void getById_ticketOfAnotherTenant_returns404() {
        ResponseEntity<JsonNode> foreign = api.get(tenantA.adminToken(), "/api/tickets/" + ticketB.id());
        ResponseEntity<JsonNode> own = api.get(tenantA.adminToken(), "/api/tickets/" + ticketA.id());

        assertThat(foreign.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(own.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void tenantIdHeader_isIgnored() {
        // The old Phase 1 mechanism: a client-supplied tenant header must have no effect.
        ResponseEntity<JsonNode> response = http.get().uri("/api/tickets")
                .header("Authorization", "Bearer " + tenantA.adminToken())
                .header("X-Tenant-Id", tenantB.id().toString())
                .retrieve().toEntity(JsonNode.class);

        assertThat(response.getBody().get("totalElements").asInt()).isEqualTo(1);
        assertThat(response.getBody().get("content").get(0).get("id").asText()).isEqualTo(ticketA.id().toString());
    }

    // ---- comments ----

    @Test
    void comments_ofAnotherTenantsTicket_cannotBeReadOrWritten() {
        ResponseEntity<JsonNode> read = api.get(tenantA.adminToken(), "/api/tickets/" + ticketB.id() + "/comments");
        ResponseEntity<JsonNode> write = api.send(HttpMethod.POST, tenantA.adminToken(),
                "/api/tickets/" + ticketB.id() + "/comments", Map.of("body", "Hello from A", "internal", false));

        assertThat(read.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(write.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // and nothing was written to B's ticket
        ResponseEntity<JsonNode> ownerView = api.get(tenantB.adminToken(), "/api/tickets/" + ticketB.id() + "/comments");
        assertThat(ownerView.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ownerView.getBody().size()).isZero();
    }

    // ---- changes ----

    @Test
    void statusAndAssignChanges_onAnotherTenantsTicket_return404AndLeaveItUntouched() {
        ResponseEntity<JsonNode> status = api.send(HttpMethod.PATCH, tenantA.adminToken(),
                "/api/tickets/" + ticketB.id() + "/status",
                Map.of("status", "CLOSED", "version", ticketB.version()));
        ResponseEntity<JsonNode> assign = api.send(HttpMethod.PATCH, tenantA.adminToken(),
                "/api/tickets/" + ticketB.id() + "/assign",
                Map.of("agentUserId", tenantA.adminId().toString(), "version", ticketB.version()));

        assertThat(status.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(assign.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        JsonNode untouched = api.get(tenantB.adminToken(), "/api/tickets/" + ticketB.id()).getBody();
        assertThat(untouched.get("status").asText()).isEqualTo("OPEN");
        assertThat(untouched.get("assignedAgentId").isNull()).isTrue();
        assertThat(untouched.get("version").asLong()).isEqualTo(ticketB.version());
    }

    @Test
    void assign_agentFromAnotherTenant_returns404AndLeavesTicketUnassigned() {
        TestApi.Member agentOfB = api.createMember(tenantB, Role.AGENT);

        ResponseEntity<JsonNode> response = api.send(HttpMethod.PATCH, tenantA.adminToken(),
                "/api/tickets/" + ticketA.id() + "/assign",
                Map.of("agentUserId", agentOfB.id().toString(), "version", ticketA.version()));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        JsonNode ticket = api.get(tenantA.adminToken(), "/api/tickets/" + ticketA.id()).getBody();
        assertThat(ticket.get("assignedAgentId").isNull()).isTrue();
    }

    // ---- identity ----

    @Test
    void sameEmailInTwoTenants_eachLogsIntoItsOwnTenantOnly() {
        String sharedEmail = "shared-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createCustomer(tenantA, sharedEmail, "PasswordA123!");
        createCustomer(tenantB, sharedEmail, "PasswordB123!");

        JsonNode loginA = login(tenantA.slug(), sharedEmail, "PasswordA123!").getBody();
        JsonNode loginB = login(tenantB.slug(), sharedEmail, "PasswordB123!").getBody();

        assertThat(loginA.get("tenantId").asText()).isEqualTo(tenantA.id().toString());
        assertThat(loginB.get("tenantId").asText()).isEqualTo(tenantB.id().toString());
        assertThat(loginA.get("userId").asText()).isNotEqualTo(loginB.get("userId").asText());

        // the other tenant's password does not work in this tenant
        assertThat(login(tenantA.slug(), sharedEmail, "PasswordB123!").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private void createCustomer(TestApi.Tenant tenant, String email, String password) {
        ResponseEntity<JsonNode> response = api.send(HttpMethod.POST, tenant.adminToken(), "/api/users", Map.of(
                "fullName", "Shared Person", "email", email, "password", password, "role", "CUSTOMER"));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private ResponseEntity<JsonNode> login(String slug, String email, String password) {
        return api.send(HttpMethod.POST, null, "/api/auth/login",
                Map.of("tenantSlug", slug, "email", email, "password", password));
    }
}