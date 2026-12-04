package com.rashid.helpdesk.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.rashid.helpdesk.enums.Role;
import com.rashid.helpdesk.enums.TicketPriority;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;

/** Test fixtures over real HTTP: every method goes through the same API a client would use. */
public class TestApi {

    public static final String PASSWORD = "Password123!";

    public record Tenant(UUID id, String slug, UUID adminId, String adminEmail, String adminToken) {
    }

    public record Member(UUID id, String email, Role role, String token) {
    }

    public record Ticket(UUID id, long version) {
    }

    private final RestClient http;

    public TestApi(RestClient http) {
        this.http = http;
    }

    // ---- fixtures ----

    /** Registers a brand-new tenant with a random slug, so tests never collide. */
    public Tenant registerTenant() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = "it-" + suffix;
        String email = "admin@" + slug + ".com";

        JsonNode body = expect(send(HttpMethod.POST, null, "/api/tenants/register", Map.of(
                "companyName", "IT Company " + suffix,
                "slug", slug,
                "adminFullName", "Admin " + suffix,
                "adminEmail", email,
                "adminPassword", PASSWORD)), HttpStatus.CREATED, "register tenant");

        return new Tenant(
                UUID.fromString(body.get("tenantId").asText()),
                slug,
                UUID.fromString(body.get("adminUserId").asText()),
                email,
                body.get("token").asText());
    }

    /** Creates an AGENT or CUSTOMER through the admin endpoint and logs them in. */
    public Member createMember(Tenant tenant, Role role) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8)
                + "@" + tenant.slug() + ".com";

        JsonNode body = expect(send(HttpMethod.POST, tenant.adminToken(), "/api/users", Map.of(
                "fullName", role.name() + " User",
                "email", email,
                "password", PASSWORD,
                "role", role.name())), HttpStatus.CREATED, "create " + role);

        return new Member(
                UUID.fromString(body.get("id").asText()),
                email,
                role,
                login(tenant.slug(), email, PASSWORD));
    }

    public String login(String tenantSlug, String email, String password) {
        JsonNode body = expect(send(HttpMethod.POST, null, "/api/auth/login", Map.of(
                "tenantSlug", tenantSlug,
                "email", email,
                "password", password)), HttpStatus.OK, "login");
        return body.get("token").asText();
    }

    public Ticket createTicket(String token, String subject, TicketPriority priority) {
        JsonNode body = expect(send(HttpMethod.POST, token, "/api/tickets", Map.of(
                "subject", subject,
                "description", "Integration test ticket",
                "priority", priority.name())), HttpStatus.CREATED, "create ticket");
        return new Ticket(UUID.fromString(body.get("id").asText()), body.get("version").asLong());
    }

    // ---- raw requests, for the calls a test wants to assert on ----

    public ResponseEntity<JsonNode> get(String token, String uri) {
        return send(HttpMethod.GET, token, uri, null);
    }

    /** token and body may be null. Error statuses are returned, not thrown. */
    public ResponseEntity<JsonNode> send(HttpMethod method, String token, String uri, Object body) {
        RestClient.RequestBodySpec request = http.method(method).uri(uri);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return request.retrieve().toEntity(JsonNode.class);
    }

    private JsonNode expect(ResponseEntity<JsonNode> response, HttpStatus expected, String action) {
        if (response.getStatusCode() != expected) {
            throw new AssertionError("Setup step '" + action + "' expected " + expected
                    + " but got " + response.getStatusCode() + ": " + response.getBody());
        }
        return response.getBody();
    }
}