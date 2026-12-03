package com.se113.movie_ticket_ms.modules.scheduling.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Scheduling's purchase gate must precede settings, Booking and seat locks. */
@Service
public class PurchaseScreenings {
    public record Screening(UUID hallId,BigDecimal price,String currency,String status,Instant startsAt) {}
    private final JdbcTemplate jdbc;
    public PurchaseScreenings(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public void gate(UUID id){jdbc.queryForObject("select pg_advisory_xact_lock_shared(movie_app.showtime_lock_key(?))",Object.class,id);}
    public Screening lock(UUID id){return screening(id,true);}
    public Screening read(UUID id){return screening(id,false);}

    private Screening screening(UUID id, boolean lock){
        return jdbc.query("select hall_id,base_price,currency,status,starts_at from movie_app.showtimes where id=?" +
            (lock ? " for update" : ""),
            (r,n)->new Screening(r.getObject(1,UUID.class),r.getBigDecimal(2),r.getString(3),r.getString(4),r.getTimestamp(5).toInstant()),id)
            .stream().findFirst().orElseThrow(PublicShowtimes.Missing::new);
    }
    public String definition(UUID id,long version){return jdbc.queryForObject("select definition::text from movie_app.showtime_revisions where showtime_id=? and version=?",String.class,id,version);}
    public boolean matches(UUID id,long version){return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from movie_app.showtimes where id=? and version=? and status='PUBLISHED')",Boolean.class,id,version));}
}
