package com.rashid.helpdesk.common;

import com.rashid.helpdesk.entity.Ticket;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void handleOptimisticLock_returns409InTheStandardErrorFormat() {
        ResponseEntity<Map<String, Object>> response = handler.handleOptimisticLock(
                new ObjectOptimisticLockingFailureException(Ticket.class, UUID.randomUUID()));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody())
                .containsEntry("status", 409)
                .containsEntry("error", "Conflict")
                .containsKey("timestamp")
                .containsKey("message");
    }
}