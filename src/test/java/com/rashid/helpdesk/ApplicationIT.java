package com.rashid.helpdesk;

import com.rashid.helpdesk.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationIT extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void migrationsCreateTheExpectedTables() {
        // The context only starts if Hibernate's schema validation accepted the entities
        // against the Flyway-built schema, so this also proves entities and migrations agree.
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);

        assertThat(tables).contains("tenants", "users", "tickets", "comments", "flyway_schema_history");
    }

    @Test
    void ticketsEndpoint_withoutToken_returns401() {
        ResponseEntity<String> response = http.get().uri("/api/tickets").retrieve().toEntity(String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}