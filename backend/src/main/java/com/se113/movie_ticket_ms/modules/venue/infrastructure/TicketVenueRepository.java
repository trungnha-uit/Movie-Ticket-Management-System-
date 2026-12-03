package com.se113.movie_ticket_ms.modules.venue.infrastructure;

import com.se113.movie_ticket_ms.modules.venue.application.TicketVenues.AdmissionWindow;
import java.util.UUID;
import com.se113.movie_ticket_ms.modules.venue.application.TicketVenues.Cinema;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TicketVenueRepository {
    private final JdbcTemplate jdbc;
    public TicketVenueRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public com.se113.movie_ticket_ms.modules.venue.application.TicketVenues.Place place(UUID hallId){
        return jdbc.queryForObject("select c.id,c.name,h.name from movie_app.halls h join movie_app.cinemas c on c.id=h.cinema_id where h.id=?",
            (r,n)->new com.se113.movie_ticket_ms.modules.venue.application.TicketVenues.Place(r.getObject(1,UUID.class),r.getString(2),r.getString(3)),hallId);
    }
    public AdmissionWindow forHall(UUID hallId) {
        return jdbc.queryForObject("""
            select c.check_in_opens_before_minutes, c.check_in_closes_after_minutes
            from movie_app.halls h join movie_app.cinemas c on c.id = h.cinema_id where h.id = ?
            """, (rs, n) -> new AdmissionWindow(rs.getInt(1), rs.getInt(2)), hallId);
    }

    public Cinema forCinema(UUID cinemaId) {
        var halls = jdbc.query("select id from movie_app.halls where cinema_id = ?",
            (rs, row) -> rs.getObject("id", UUID.class), cinemaId);
        return jdbc.queryForObject("""
            select name, check_in_opens_before_minutes, check_in_closes_after_minutes
            from movie_app.cinemas where id = ?
            """, (rs, row) -> new Cinema(
                rs.getString("name"), new AdmissionWindow(rs.getInt("check_in_opens_before_minutes"),
                    rs.getInt("check_in_closes_after_minutes")), halls), cinemaId);
    }
}
