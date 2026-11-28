package com.se113.movie_ticket_ms.modules.payment.application;

import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** Payment owns the unresolved-attempt guard; Scheduling supplies Booking IDs. */
@Service
public class ScreeningPayments {
    private final NamedParameterJdbcTemplate jdbc;
    public ScreeningPayments(NamedParameterJdbcTemplate jdbc){this.jdbc=jdbc;}
    public boolean hasUnresolved(Collection<UUID> bookingIds){
        return !bookingIds.isEmpty()&&Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from movie_app.payment_attempts where booking_id in (:ids) and status in ('CREATED','PENDING','UNKNOWN'))",Map.of("ids",bookingIds),Boolean.class));
    }
}
