package com.rashid.helpdesk;

import com.fasterxml.jackson.databind.JsonNode;
import com.rashid.helpdesk.enums.Role;
import com.rashid.helpdesk.enums.TicketPriority;
import com.rashid.helpdesk.support.AbstractIntegrationTest;
import com.rashid.helpdesk.support.TestApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.OK;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

class RoleAndVisibilityIT extends AbstractIntegrationTest {

    private TestApi.Tenant tenant;
    private TestApi.Member agent;
    private TestApi.Member customer1;
    private TestApi.Member customer2;
    private TestApi.Ticket ticket1;
    private TestApi.Ticket ticket2;

    @BeforeEach
    void createTenantWithStaffCustomersAndTickets() {
        tenant = api.registerTenant();
        agent = api.createMember(tenant, Role.AGENT);
        customer1 = api.createMember(tenant, Role.CUSTOMER);
        customer2 = api.createMember(tenant, Role.CUSTOMER);
        ticket1 = api.createTicket(customer1.token(), "Customer one problem", TicketPriority.MEDIUM);
        ticket2 = api.createTicket(customer2.token(), "Customer two problem", TicketPriority.LOW);

        // The agent leaves a public reply and an internal note on customer one's ticket.
        assertThat(postComment(agent.token(), ticket1, "We are looking into it", false).getStatusCode())
                .isEqualTo(CREATED);
        assertThat(postComment(agent.token(), ticket1, "Internal: check the logs", true).getStatusCode())
                .isEqualTo(CREATED);
    }

    // ---- who sees which tickets ----

    @Test
    void customer_listsOnlyOwnTickets() {
        JsonNode list1 = api.get(customer1.token(), "/api/tickets").getBody();
        JsonNode list2 = api.get(customer2.token(), "/api/tickets").getBody();

        assertThat(list1.get("totalElements").asInt()).isEqualTo(1);
        assertThat(list1.get("content").get(0).get("id").asText()).isEqualTo(ticket1.id().toString());
        assertThat(list2.get("totalElements").asInt()).isEqualTo(1);
        assertThat(list2.get("content").get(0).get("id").asText()).isEqualTo(ticket2.id().toString());
    }

    @Test
    void agentAndAdmin_seeAllTicketsInTheTenant() {
        assertThat(api.get(agent.token(), "/api/tickets").getBody().get("totalElements").asInt()).isEqualTo(2);
        assertThat(api.get(tenant.adminToken(), "/api/tickets").getBody().get("totalElements").asInt()).isEqualTo(2);
    }

    @Test
    void customer_cannotOpenAnotherCustomersTicket() {
        assertThat(api.get(customer1.token(), "/api/tickets/" + ticket2.id()).getStatusCode()).isEqualTo(NOT_FOUND);
        assertThat(api.get(customer1.token(), "/api/tickets/" + ticket1.id()).getStatusCode()).isEqualTo(OK);
    }

    // ---- comments ----

    @Test
    void customer_cannotReadOrCommentOnAnotherCustomersTicket() {
        ResponseEntity<JsonNode> read = api.get(customer1.token(), "/api/tickets/" + ticket2.id() + "/comments");
        ResponseEntity<JsonNode> write = postComment(customer1.token(), ticket2, "Hello", false);

        assertThat(read.getStatusCode()).isEqualTo(NOT_FOUND);
        assertThat(write.getStatusCode()).isEqualTo(NOT_FOUND);
    }

    @Test
    void internalNotes_areHiddenFromCustomersButVisibleToStaff() {
        String uri = "/api/tickets/" + ticket1.id() + "/comments";

        JsonNode asCustomer = api.get(customer1.token(), uri).getBody();
        JsonNode asAgent = api.get(agent.token(), uri).getBody();
        JsonNode asAdmin = api.get(tenant.adminToken(), uri).getBody();

        assertThat(asCustomer.size()).isEqualTo(1);
        assertThat(asCustomer.get(0).get("internal").asBoolean()).isFalse();
        assertThat(asAgent.size()).isEqualTo(2);
        assertThat(asAdmin.size()).isEqualTo(2);
    }

    @Test
    void customer_cannotPostInternalNotes_butCanReplyPublicly() {
        ResponseEntity<JsonNode> internal = postComment(customer1.token(), ticket1, "secret", true);
        ResponseEntity<JsonNode> publicReply = postComment(customer1.token(), ticket1, "Any update?", false);

        assertThat(internal.getStatusCode()).isEqualTo(BAD_REQUEST);
        assertThat(publicReply.getStatusCode()).isEqualTo(CREATED);

        // 2 comments from setup + the public reply; the rejected note was not stored
        JsonNode asAgent = api.get(agent.token(), "/api/tickets/" + ticket1.id() + "/comments").getBody();
        assertThat(asAgent.size()).isEqualTo(3);
    }

    @Test
    void creatorAndAuthor_comeFromTheToken_notFromTheRequestBody() {
        ResponseEntity<JsonNode> ticket = api.send(HttpMethod.POST, customer1.token(), "/api/tickets", Map.of(
                "subject", "Spoof attempt",
                "description", "d",
                "priority", "LOW",
                "createdByUserId", customer2.id().toString()));
        ResponseEntity<JsonNode> comment = api.send(HttpMethod.POST, customer1.token(),
                "/api/tickets/" + ticket1.id() + "/comments", Map.of(
                        "body", "hi",
                        "internal", false,
                        "authorUserId", customer2.id().toString()));

        assertThat(ticket.getStatusCode()).isEqualTo(CREATED);
        assertThat(ticket.getBody().get("createdByUserId").asText()).isEqualTo(customer1.id().toString());
        assertThat(comment.getStatusCode()).isEqualTo(CREATED);
        assertThat(comment.getBody().get("authorId").asText()).isEqualTo(customer1.id().toString());
    }

    // ---- who may change tickets ----

    @Test
    void customer_cannotChangeStatusOrAssign_butAgentCan() {
        String base = "/api/tickets/" + ticket1.id();

        ResponseEntity<JsonNode> statusByCustomer = api.send(HttpMethod.PATCH, customer1.token(), base + "/status",
                Map.of("status", "CLOSED", "version", ticket1.version()));
        ResponseEntity<JsonNode> assignByCustomer = api.send(HttpMethod.PATCH, customer1.token(), base + "/assign",
                Map.of("agentUserId", agent.id().toString(), "version", ticket1.version()));

        assertThat(statusByCustomer.getStatusCode()).isEqualTo(FORBIDDEN);
        assertThat(assignByCustomer.getStatusCode()).isEqualTo(FORBIDDEN);

        JsonNode unchanged = api.get(tenant.adminToken(), base).getBody();
        assertThat(unchanged.get("status").asText()).isEqualTo("OPEN");
        assertThat(unchanged.get("assignedAgentId").isNull()).isTrue();
        assertThat(unchanged.get("version").asLong()).isEqualTo(ticket1.version());

        ResponseEntity<JsonNode> statusByAgent = api.send(HttpMethod.PATCH, agent.token(), base + "/status",
                Map.of("status", "IN_PROGRESS", "version", ticket1.version()));

        assertThat(statusByAgent.getStatusCode()).isEqualTo(OK);
        assertThat(statusByAgent.getBody().get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(statusByAgent.getBody().get("version").asLong()).isEqualTo(ticket1.version() + 1);
    }

    @Test
    void assign_customerAsAssignee_returns400() {
        ResponseEntity<JsonNode> response = api.send(HttpMethod.PATCH, agent.token(),
                "/api/tickets/" + ticket1.id() + "/assign",
                Map.of("agentUserId", customer2.id().toString(), "version", ticket1.version()));

        assertThat(response.getStatusCode()).isEqualTo(BAD_REQUEST);
    }

    // ---- user management ----

    @Test
    void userCreation_isAdminOnly() {
        Map<String, String> body = newUserBody("AGENT");

        assertThat(api.send(HttpMethod.POST, customer1.token(), "/api/users", body).getStatusCode()).isEqualTo(FORBIDDEN);
        assertThat(api.send(HttpMethod.POST, agent.token(), "/api/users", body).getStatusCode()).isEqualTo(FORBIDDEN);
        assertThat(api.send(HttpMethod.POST, tenant.adminToken(), "/api/users", body).getStatusCode()).isEqualTo(CREATED);
    }

    @Test
    void admin_cannotCreateAnotherAdminThroughTheUserEndpoint() {
        ResponseEntity<JsonNode> response = api.send(HttpMethod.POST, tenant.adminToken(), "/api/users",
                newUserBody("ADMIN"));

        assertThat(response.getStatusCode()).isEqualTo(BAD_REQUEST);
    }

    // ---- error shapes over real HTTP ----

    @Test
    void unauthenticated_returns401_andDeniedRole_returns403_bothAsJson() {
        ResponseEntity<JsonNode> noToken = api.get(null, "/api/tickets");
        ResponseEntity<JsonNode> denied = api.send(HttpMethod.POST, customer1.token(), "/api/users", newUserBody("AGENT"));

        assertThat(noToken.getStatusCode()).isEqualTo(UNAUTHORIZED);
        assertThat(noToken.getBody().get("error").asText()).isEqualTo("Unauthorized");

        // Over a real port a denied role must stay 403. Before RestAccessDeniedHandler it surfaced as 401,
        // because the container's error dispatch looked anonymous. MockMvc cannot reproduce that.
        assertThat(denied.getStatusCode()).isEqualTo(FORBIDDEN);
        assertThat(denied.getBody().get("error").asText()).isEqualTo("Forbidden");
    }

    // ---- helpers ----

    private ResponseEntity<JsonNode> postComment(String token, TestApi.Ticket ticket, String body, boolean internal) {
        return api.send(HttpMethod.POST, token, "/api/tickets/" + ticket.id() + "/comments",
                Map.of("body", body, "internal", internal));
    }

    private Map<String, String> newUserBody(String role) {
        return Map.of(
                "fullName", "New Person",
                "email", "new-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com",
                "password", TestApi.PASSWORD,
                "role", role);
    }
}