package com.se113.movie_ticket_ms.modules.tickets.infrastructure;

import com.se113.movie_ticket_ms.modules.tickets.application.TicketAdmissions.AdmissionTicket;
import com.se113.movie_ticket_ms.modules.tickets.application.TicketAdmissions.Rights;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TicketAdmissionRepository {
    private final JdbcTemplate jdbc;

    public TicketAdmissionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<AdmissionTicket> forCode(String hash) {
        return find("t.qr_token_hash = ?", hash);
    }

    public Optional<AdmissionTicket> forBooking(UUID id) {
        return find("t.booking_id = ?",id);
    }

    private Optional<AdmissionTicket> find(String predicate, Object value) {
        return jdbc.query("""
            select r.* from movie_app.tickets t
            join movie_app.ticket_admission_rights r on r.ticket_id = t.id
            where """ + " " + predicate, (rs, row) -> new AdmissionTicket(rs.getObject("ticket_id", UUID.class),
                rs.getObject("booking_id", UUID.class), new Rights(rs.getInt("purchased_count"),
                    rs.getInt("admitted_count"), rs.getInt("refunded_count"), rs.getInt("blocked_count"),
                    rs.getInt("remaining_admissions"), rs.getString("rights_status"))), value).stream().findFirst();
    }
}
