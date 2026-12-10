package com.se113.movie_ticket_ms.modules.booking.application;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes D10 evidence in the authorized detail or export transaction. */
@Service
public class TransactionAccess {
    private final JdbcTemplate jdbc;

    public TransactionAccess(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public enum Purpose { DETAIL, DETAIL_EXPORT }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actor, UUID booking, Purpose purpose) {
        jdbc.query("select movie_app.record_intentional_access(?, ?, ?)",
            (org.springframework.jdbc.core.RowCallbackHandler) row -> {}, actor, booking, purpose.name());
    }
}
