package com.se113.movie_ticket_ms.modules.identity.infrastructure;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StaffCinemaRepository {
    private final JdbcTemplate jdbc;

    public StaffCinemaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UUID> assignedCinema(UUID staffId, boolean lock) {
        String sql = "select cinema_id from movie_app.staff_cinema_assignments where staff_id = ?";
        return jdbc.query(sql + (lock ? " for share" : ""),
            (rs, row) -> rs.getObject("cinema_id", UUID.class), staffId).stream().findFirst();
    }

    public record Assignment(UUID staffId, UUID cinemaId, long version, java.time.Instant changedAt) {}

    public boolean isStaff(UUID staffId, boolean lock) {
        return !jdbc.query("select id from movie_app.users where id=? and role='CINEMA_STAFF'" +
            (lock ? " for no key update" : ""), (rs, row) -> rs.getObject(1, UUID.class), staffId).isEmpty();
    }

    public Assignment assignment(UUID staffId) {
        return jdbc.query("""
            select a.cinema_id, a.assigned_at, coalesce((select max(id)
                from movie_app.staff_cinema_assignment_audit where staff_id=a.staff_id),0) version
            from movie_app.staff_cinema_assignments a where a.staff_id=?
            """, (rs, row) -> new Assignment(staffId, rs.getObject("cinema_id", UUID.class),
                rs.getLong("version"), rs.getTimestamp("assigned_at").toInstant()), staffId)
            .stream().findFirst().orElse(new Assignment(staffId, null, 0, null));
    }

    public void assign(UUID staffId, UUID cinemaId, UUID admin, boolean first) {
        if (first) {
            jdbc.update("insert into movie_app.staff_cinema_assignments(staff_id,cinema_id,assigned_by) values(?,?,?)",
                staffId, cinemaId, admin);
        } else {
            jdbc.update("update movie_app.staff_cinema_assignments set cinema_id=?,assigned_by=? where staff_id=?",
                cinemaId, admin, staffId);
        }
    }
}
