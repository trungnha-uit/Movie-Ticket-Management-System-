package com.se113.movie_ticket_ms.modules.booking.application;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Booking-owned inventory operations join Scheduling's outer transaction. */
@Service
public class ScreeningInventory {
    private final JdbcTemplate jdbc;
    public ScreeningInventory(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public static class PurchaseConflict extends RuntimeException {
        public PurchaseConflict(String message){super(message);}
    }
    public void initialize(UUID showtime,UUID hall,List<UUID> seats) {
        if(seats.isEmpty())throw new PurchaseConflict("Hall needs its complete predefined physical seats.");
        jdbc.batchUpdate("insert into movie_app.showtime_seats(showtime_id,hall_id,seat_id) values (?,?,?)",seats,seats.size(),(ps,seat)->{
            ps.setObject(1,showtime);ps.setObject(2,hall);ps.setObject(3,seat);
        });
    }
    public void assertMutable(UUID showtime) {
        boolean blocked=Boolean.TRUE.equals(jdbc.queryForObject("""
            select exists(select 1 from movie_app.bookings where showtime_id=? and
                (status='CONFIRMED' or (status='HELD' and hold_expires_at>clock_timestamp())))
              or exists(select 1 from movie_app.showtime_seats where showtime_id=? and state='HELD' and hold_expires_at>clock_timestamp())
            """,Boolean.class,showtime,showtime));
        if(blocked)throw new PurchaseConflict("Showtime has confirmed purchases or unexpired held seats.");
    }
    public void clearUnused(UUID showtime) {
        if(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from movie_app.bookings where showtime_id=?)",Boolean.class,showtime)))
            throw new PurchaseConflict("Hall cannot change after Booking history exists; keep original physical-seat relationships.");
        jdbc.update("delete from movie_app.showtime_seats where showtime_id=?",showtime);
    }
    public List<UUID> bookingIds(UUID showtime){
        return jdbc.query("select id from movie_app.bookings where showtime_id=? order by id",(rs,n)->rs.getObject(1,UUID.class),showtime);
    }
}
