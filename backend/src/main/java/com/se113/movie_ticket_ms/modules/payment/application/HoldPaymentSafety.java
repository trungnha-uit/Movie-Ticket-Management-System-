package com.se113.movie_ticket_ms.modules.payment.application;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Call with the Booking locked, before releasing seats. Never queries a provider. */
@Service
public class HoldPaymentSafety {
    private final JdbcTemplate jdbc;
    public HoldPaymentSafety(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public boolean canRelease(UUID booking){
        // UNKNOWN and in-flight operations remain durable reconciliation work for G6.
        // Ignore is_active: a capture/uncertain result is unsafe even if its flag is stale.
        return !Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from movie_app.payment_attempts where booking_id=? and status in ('CREATED','PENDING','UNKNOWN','SUCCESS'))",Boolean.class,booking));
    }
}
