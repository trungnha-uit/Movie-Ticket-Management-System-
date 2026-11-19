package com.se113.movie_ticket_ms.modules.booking.infrastructure;

import com.se113.movie_ticket_ms.modules.booking.application.BookingSettings;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BookingSettingsRepository {
    private final JdbcTemplate jdbc;
    public BookingSettingsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private BookingSettings.Version row(ResultSet rs, int index) throws SQLException {
        return new BookingSettings.Version(rs.getLong("id"), rs.getInt("max_seats"),
            rs.getInt("m_seat_holds"), rs.getInt("m_movie_gap"), rs.getInt("m_refund"),
            rs.getTimestamp("effective_at").toInstant(), rs.getObject("changed_by", UUID.class));
    }

    public BookingSettings.Version current(boolean lock) {
        if (lock) jdbc.queryForObject("select version_id from movie_app.current_system_settings where singleton for share", Long.class);
        return jdbc.queryForObject("""
            select v.* from movie_app.system_setting_versions v
            join movie_app.current_system_settings c on c.version_id = v.id where c.singleton
            """, this::row);
    }

    public BookingSettings.Version change(UUID admin, long expectedVersion, BookingSettings.Values values) {
        // Lock before comparison: a concurrent writer waits, then sees the committed new pointer.
        long actual = jdbc.queryForObject("select version_id from movie_app.current_system_settings where singleton for update", Long.class);
        if (actual != expectedVersion) throw new BookingSettings.Conflict();
        long id = jdbc.queryForObject("select movie_app.change_system_settings(?, ?, ?, ?, ?, ?)", Long.class,
            admin, expectedVersion, values.maxSeats(), values.holdMinutes(), values.bufferMinutes(), values.refundMinutes());
        return jdbc.queryForObject("select * from movie_app.system_setting_versions where id = ?", this::row, id);
    }
}
