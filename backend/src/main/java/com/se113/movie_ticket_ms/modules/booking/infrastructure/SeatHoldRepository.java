package com.se113.movie_ticket_ms.modules.booking.infrastructure;

import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Booking-owned allocation and purchase snapshots. Physical labels come from Venue. */
@Repository
public class SeatHoldRepository {
    public record Allocation(UUID seatId,String state,UUID bookingId) {}
    public record Hold(UUID id,UUID showtimeId,String status,Instant deadline,String total,String currency,
        long settingsVersion,int maxSeats,int holdMinutes,int refundMinutes,List<UUID> seatIds) {}
    private final NamedParameterJdbcTemplate jdbc;
    public SeatHoldRepository(NamedParameterJdbcTemplate jdbc){this.jdbc=jdbc;}
    public Instant now(){return jdbc.getJdbcTemplate().queryForObject("select clock_timestamp()",java.sql.Timestamp.class).toInstant();}
    public List<Allocation> seats(UUID showtime){
        return jdbc.query("select seat_id,state,booking_id from movie_app.showtime_seats where showtime_id=:id order by seat_id",
            Map.of("id",showtime),(r,n)->new Allocation(r.getObject(1,UUID.class),r.getString(2),r.getObject(3,UUID.class)));
    }
    public List<Hold> active(UUID actor,UUID showtime){
        return find("customer_id=:actor and showtime_id=:showtime and channel='ONLINE' and status='HELD' and hold_expires_at>clock_timestamp()",
            Map.of("actor",actor,"showtime",showtime));
    }
    public List<Hold> find(String filter,Map<String,?> params){
        return jdbc.query("select * from movie_app.bookings where "+filter+" order by created_at,id",params,(r,n)->{
            UUID id=r.getObject("id",UUID.class);
            var seats=jdbc.query("select seat_id from movie_app.booking_seats where booking_id=:id order by seat_id",Map.of("id",id),(s,i)->s.getObject(1,UUID.class));
            return new Hold(id,r.getObject("showtime_id",UUID.class),r.getString("status"),r.getTimestamp("hold_expires_at").toInstant(),
                r.getBigDecimal("total_amount").toPlainString(),r.getString("currency"),r.getLong("settings_version_id"),r.getInt("captured_max_seats"),
                r.getInt("captured_hold_minutes"),r.getInt("captured_refund_minutes"),seats);
        });
    }
}
