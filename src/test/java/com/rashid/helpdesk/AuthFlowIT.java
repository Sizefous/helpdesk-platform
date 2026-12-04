package com.rashid.helpdesk;

import com.fasterxml.jackson.databind.JsonNode;
import com.rashid.helpdesk.enums.Role;
import com.rashid.helpdesk.enums.TicketPriority;
import com.rashid.helpdesk.support.AbstractIntegrationTest;
import com.rashid.helpdesk.support.TestApi;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AuthFlowIT extends AbstractIntegrationTest {

    @Test
    void registration_returnsTokenThatAuthenticatesRequests() {
        TestApi.Tenant tenant = api.registerTenant();

        ResponseEntity<JsonNode> response = api.get(tenant.adminToken(), "/api/tickets");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("totalElements").asInt()).isZero();
    }

    @Test
    void login_correctCredentials_returnsTokenWithUserInfo() {
        TestApi.Tenant tenant = api.registerTenant();

        ResponseEntity<JsonNode> response = api.send(HttpMethod.POST, null, "/api/auth/login", Map.of(
                "tenantSlug", tenant.slug(),
                "email", tenant.adminEmail(),
                "password", TestApi.PASSWORD));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("role").asText()).isEqualTo("ADMIN");
        assertThat(response.getBody().get("tenantId").asText()).isEqualTo(tenant.id().toString());
        assertThat(response.getBody().get("token").asText()).isNotBlank();
    }

    @Test
    void login_wrongPasswordAndUnknownTenant_areIndistinguishable() {
        TestApi.Tenant tenant = api.registerTenant();

        ResponseEntity<JsonNode> wrongPassword = api.send(HttpMethod.POST, null, "/api/auth/login", Map.of(
                "tenantSlug", tenant.slug(), "email", tenant.adminEmail(), "password", "not-the-password"));
        ResponseEntity<JsonNode> unknownTenant = api.send(HttpMethod.POST, null, "/api/auth/login", Map.of(
                "tenantSlug", "no-such-tenant", "email", tenant.adminEmail(), "password", TestApi.PASSWORD));

        assertThat(wrongPassword.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unknownTenant.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        // Same message either way, so a caller cannot tell which tenants or emails exist.
        assertThat(wrongPassword.getBody().get("message").asText()).isEqualTo("Invalid email or password");
        assertThat(unknownTenant.getBody().get("message").asText())
                .isEqualTo(wrongPassword.getBody().get("message").asText());
    }

    @Test
    void register_duplicateSlug_returns409() {
        TestApi.Tenant existing = api.registerTenant();

        ResponseEntity<JsonNode> response = api.send(HttpMethod.POST, null, "/api/tenants/register", Map.of(
                "companyName", "A Different Company Name",
                "slug", existing.slug(),
                "adminFullName", "Someone",
                "adminEmail", "someone@elsewhere.com",
                "adminPassword", TestApi.PASSWORD));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void garbageToken_returns401() {
        ResponseEntity<JsonNode> response = api.get("garbage.token.value", "/api/tickets");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().get("status").asInt()).isEqualTo(401);
    }

    @Test
    void createdTicket_startsAtVersionZeroAndAppearsInTheList() {
        TestApi.Tenant tenant = api.registerTenant();
        TestApi.Member customer = api.createMember(tenant, Role.CUSTOMER);

        TestApi.Ticket ticket = api.createTicket(customer.token(), "Printer is on fire", TicketPriority.URGENT);

        assertThat(ticket.version()).isZero();
        ResponseEntity<JsonNode> list = api.get(customer.token(), "/api/tickets");
        assertThat(list.getBody().get("totalElements").asInt()).isEqualTo(1);
        assertThat(list.getBody().get("content").get(0).get("id").asText()).isEqualTo(ticket.id().toString());
    }
}