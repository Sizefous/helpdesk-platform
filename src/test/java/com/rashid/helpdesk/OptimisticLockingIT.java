package com.rashid.helpdesk;

import com.fasterxml.jackson.databind.JsonNode;
import com.rashid.helpdesk.enums.TicketPriority;
import com.rashid.helpdesk.support.AbstractIntegrationTest;
import com.rashid.helpdesk.support.TestApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.OK;

class OptimisticLockingIT extends AbstractIntegrationTest {

    private TestApi.Tenant tenant;
    private TestApi.Ticket ticket;

    @BeforeEach
    void createContendedTicket() {
        tenant = api.registerTenant();
        ticket = api.createTicket(tenant.adminToken(), "Contended ticket", TicketPriority.HIGH);
    }

    @Test
    void version_startsAtZeroAndGrowsWithEachSuccessfulChange() {
        ResponseEntity<JsonNode> first = changeStatus("IN_PROGRESS", 0);
        ResponseEntity<JsonNode> second = changeStatus("RESOLVED", 1);

        assertThat(ticket.version()).isZero();
        assertThat(first.getStatusCode()).isEqualTo(OK);
        assertThat(first.getBody().get("version").asLong()).isEqualTo(1);
        assertThat(second.getStatusCode()).isEqualTo(OK);
        assertThat(second.getBody().get("version").asLong()).isEqualTo(2);
    }

    @Test
    void staleStatusChange_returns409AndKeepsTheNewerChange() {
        changeStatus("IN_PROGRESS", 0); // the ticket is now at version 1

        ResponseEntity<JsonNode> stale = changeStatus("CLOSED", 0);

        assertThat(stale.getStatusCode()).isEqualTo(CONFLICT);
        JsonNode current = api.get(tenant.adminToken(), "/api/tickets/" + ticket.id()).getBody();
        assertThat(current.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(current.get("version").asLong()).isEqualTo(1);
    }

    @Test
    void staleAssign_returns409() {
        changeStatus("IN_PROGRESS", 0);

        ResponseEntity<JsonNode> stale = api.send(HttpMethod.PATCH, tenant.adminToken(),
                "/api/tickets/" + ticket.id() + "/assign",
                Map.of("agentUserId", tenant.adminId().toString(), "version", 0));

        assertThat(stale.getStatusCode()).isEqualTo(CONFLICT);
    }

    @Test
    void missingVersion_returns400() {
        ResponseEntity<JsonNode> response = api.send(HttpMethod.PATCH, tenant.adminToken(),
                "/api/tickets/" + ticket.id() + "/status", Map.of("status", "IN_PROGRESS"));

        assertThat(response.getStatusCode()).isEqualTo(BAD_REQUEST);
    }

    @Test
    void concurrentChangesWithTheSameVersion_exactlyOneSucceeds() throws Exception {
        // None of these equals the current status (OPEN): an unchanged ticket is not updated,
        // so its version would not move and more than one request could "succeed".
        String[] statuses = {"IN_PROGRESS", "RESOLVED", "CLOSED", "IN_PROGRESS", "RESOLVED", "CLOSED"};
        int requests = statuses.length;

        ExecutorService pool = Executors.newFixedThreadPool(requests);
        CountDownLatch ready = new CountDownLatch(requests);
        CountDownLatch go = new CountDownLatch(1);
        List<HttpStatusCode> codes = new ArrayList<>();
        try {
            List<Future<HttpStatusCode>> futures = new ArrayList<>();
            for (String status : statuses) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await(); // every request waits here, then all are released together
                    return changeStatus(status, 0).getStatusCode();
                }));
            }
            ready.await();
            go.countDown();
            for (Future<HttpStatusCode> future : futures) {
                codes.add(future.get(30, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        // One winner, everyone else a clean 409, and never a 500.
        assertThat(codes).filteredOn(code -> code.value() == 200).hasSize(1);
        assertThat(codes).filteredOn(code -> code.value() == 409).hasSize(requests - 1);

        JsonNode current = api.get(tenant.adminToken(), "/api/tickets/" + ticket.id()).getBody();
        assertThat(current.get("version").asLong()).isEqualTo(1);
        assertThat(current.get("status").asText()).isIn("IN_PROGRESS", "RESOLVED", "CLOSED");
    }

    private ResponseEntity<JsonNode> changeStatus(String status, long version) {
        return api.send(HttpMethod.PATCH, tenant.adminToken(),
                "/api/tickets/" + ticket.id() + "/status", Map.of("status", status, "version", version));
    }
}