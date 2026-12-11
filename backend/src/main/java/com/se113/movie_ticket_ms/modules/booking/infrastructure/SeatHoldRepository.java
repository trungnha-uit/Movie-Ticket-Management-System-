package com.se113.movie_ticket_ms.modules.booking.infrastructure;

import java.time.Instant;
import java.util.*;
import java.math.BigDecimal;
import com.se113.movie_ticket_ms.modules.booking.application.CheckoutConcessions;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Booking-owned allocation and purchase snapshots. Physical labels come from Venue. */
@Repository
public class SeatHoldRepository {
    public record CounterBuyer(String name, String contact, String method) {}
    public record CounterDetails(UUID cinemaId, UUID staffId, CounterBuyer buyer) {}
    public record Allocation(UUID seatId,String state,UUID bookingId) {}
    public record Hold(UUID id,UUID showtimeId,String status,Instant deadline,String total,String currency,
        long settingsVersion,int maxSeats,int holdMinutes,int refundMinutes,List<UUID> seatIds,
        List<CheckoutConcessions.Line> concessions,int concessionsRevision) {}
    private final JsonMapper json = JsonMapper.builder().build();
    private final NamedParameterJdbcTemplate jdbc;
    public SeatHoldRepository(NamedParameterJdbcTemplate jdbc){this.jdbc=jdbc;}
    public Instant now(){return jdbc.getJdbcTemplate().queryForObject("select clock_timestamp()",java.sql.Timestamp.class).toInstant();}
    public void requestLock(UUID key){jdbc.getJdbcTemplate().queryForObject("select pg_advisory_xact_lock(hashtextextended(?::text,5245))",Object.class,key.toString());}
    public Optional<Hold> byKey(UUID key){return find("creation_request_id=:key",Map.of("key",key)).stream().findFirst();}
    public Hold owned(UUID actor,UUID id){
        return find("id=:id and customer_id=:actor and channel='ONLINE'",Map.of("id",id,"actor",actor)).stream().findFirst().orElseThrow(com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Missing::new);
    }
    public Hold lock(UUID id){
        var found=jdbc.query("select id from movie_app.bookings where id=:id for update",Map.of("id",id),(r,n)->r.getObject(1,UUID.class));
        return found.isEmpty()?null:find("id=:id",Map.of("id",id)).getFirst();
    }
    public List<UUID> expiredCandidates(UUID after){
        return jdbc.query("select id from movie_app.bookings where status='HELD' and hold_expires_at<=clock_timestamp() and (cast(:after as uuid) is null or id>cast(:after as uuid)) order by id limit 100",
            new org.springframework.jdbc.core.namedparam.MapSqlParameterSource().addValue("after",after,java.sql.Types.OTHER),(r,n)->r.getObject(1,UUID.class));
    }
    public void end(Hold hold,String status){
        lockSeats(hold.showtimeId(),hold.seatIds());
        var params=Map.of("id",hold.id(),"status",status,"showtime",hold.showtimeId());
        jdbc.update("update movie_app.bookings set status=:status where id=:id and status='HELD'",params);
        jdbc.update("update movie_app.showtime_seats set state='AVAILABLE',booking_id=null,hold_expires_at=null where showtime_id=:showtime and booking_id=:id and state='HELD'",params);
    }
    public com.se113.movie_ticket_ms.modules.booking.application.BookingPurchases.Purchase reference(UUID id){
        return jdbc.queryForObject("select b.customer_id,r.version,b.buyer_name,b.buyer_contact,b.counter_cinema_id from movie_app.bookings b join movie_app.booking_screening_revisions r on r.booking_id=b.id where b.id=:id",Map.of("id",id),
            (r,n)->new com.se113.movie_ticket_ms.modules.booking.application.BookingPurchases.Purchase(r.getObject(1,UUID.class),r.getLong(2),r.getString(3),r.getString(4),r.getObject(5,UUID.class)));
    }
    public long screeningVersion(UUID id) {
        return jdbc.queryForObject("select version from movie_app.booking_screening_revisions where booking_id=:id",
            Map.of("id", id), Long.class);
    }
    public void confirm(Hold hold){
        jdbc.update("update movie_app.bookings set status='CONFIRMED',confirmed_at=clock_timestamp() where id=:id",Map.of("id",hold.id()));
        jdbc.update("update movie_app.showtime_seats set state='BOOKED',booking_id=:id,hold_expires_at=null where showtime_id=:showtime and seat_id in (:seats)",Map.of("id",hold.id(),"showtime",hold.showtimeId(),"seats",hold.seatIds()));
    }
    public void resolution(Hold hold,String status){
        if(hold.status().equals("CONFIRMED"))return;
        lockSeats(hold.showtimeId(),hold.seatIds());
        jdbc.update("update movie_app.bookings set status=:status where id=:id and status<>'CONFIRMED'",Map.of("id",hold.id(),"status",status));
        jdbc.update("update movie_app.showtime_seats set state='AVAILABLE',booking_id=null,hold_expires_at=null where booking_id=:id and state='HELD'",Map.of("id",hold.id()));
    }
    public boolean owns(UUID actor,UUID id){return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from movie_app.bookings where id=:id and customer_id=:actor and channel='ONLINE')",Map.of("id",id,"actor",actor),Boolean.class));}
    public void updateConcessions(Hold hold, List<CheckoutConcessions.Line> lines) {
        var added = lines.stream().map(line -> line.price().multiply(BigDecimal.valueOf(line.quantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        jdbc.update("""
            update movie_app.bookings set total_amount = total_amount - movie_app.concessions_total(concessions) + :added,
                concessions = cast(:lines as jsonb), concessions_revision = concessions_revision + 1 where id = :id
            """, Map.of("added", added, "lines", json.writeValueAsString(lines), "id", hold.id()));
    }
    public List<Allocation> lockSeats(UUID showtime,List<UUID> seats){
        return jdbc.query("select seat_id,state,booking_id from movie_app.showtime_seats where showtime_id=:id and seat_id in (:seats) order by seat_id for update",
            Map.of("id",showtime,"seats",seats),(r,n)->new Allocation(r.getObject(1,UUID.class),r.getString(2),r.getObject(3,UUID.class)));
    }
    public UUID create(UUID actor,UUID showtime,List<UUID> seats,UUID key,java.math.BigDecimal price,String currency,CounterBuyer buyer){
        var params=new HashMap<String,Object>(Map.of("actor",actor,"showtime",showtime,"count",seats.size(),"key",key,"total",price.multiply(java.math.BigDecimal.valueOf(seats.size())),"currency",currency));
        UUID id;
        if (buyer == null) {
            id = jdbc.queryForObject("""
                insert into movie_app.bookings(customer_id,showtime_id,seat_count,creation_request_id,total_amount,currency,hold_started_at,hold_expires_at)
                values(:actor,:showtime,:count,:key,:total,:currency,clock_timestamp(),clock_timestamp()) returning id
                """, params, UUID.class);
        } else {
            params.put("name", buyer.name());
            params.put("contact", buyer.contact());
            params.put("method", buyer.method());
            id = jdbc.queryForObject("""
                insert into movie_app.bookings(showtime_id,seat_count,creation_request_id,total_amount,currency,hold_started_at,hold_expires_at,
                    channel,buyer_name,buyer_contact,created_by_staff_id,counter_payment_method)
                values(:showtime,:count,:key,:total,:currency,clock_timestamp(),clock_timestamp(),'COUNTER',:name,:contact,:actor,:method)
                returning id
                """, params, UUID.class);
        }
        params.put("id",id);params.put("price",price);params.put("seats",seats);
        jdbc.update("insert into movie_app.booking_seats(booking_id,showtime_id,seat_id,unit_price) select :id,:showtime,seat_id,:price from movie_app.showtime_seats where showtime_id=:showtime and seat_id in (:seats)",params);
        int acquired=jdbc.update("update movie_app.showtime_seats set state='HELD',booking_id=:id,hold_expires_at=(select hold_expires_at from movie_app.bookings where id=:id) where showtime_id=:showtime and seat_id in (:seats) and state='AVAILABLE'",params);
        if(acquired!=seats.size())throw new IllegalStateException("Seat lock contract violated");
        return id;
    }
    public Optional<CounterDetails> counter(UUID id) {
        return jdbc.query("""
            select counter_cinema_id,created_by_staff_id,buyer_name,buyer_contact,counter_payment_method
            from movie_app.bookings where id=:id and channel='COUNTER'
            """, Map.of("id",id), (rs, row) -> new CounterDetails(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),
                new CounterBuyer(rs.getString(3),rs.getString(4),rs.getString(5)))).stream().findFirst();
    }

    public List<Hold> counterPage(UUID cinema, int page) {
        var ids = jdbc.query("""
            select id from movie_app.bookings where channel='COUNTER' and counter_cinema_id=:cinema
            order by created_at desc,id desc limit 26 offset :offset
            """, Map.of("cinema",cinema,"offset",25L*page),(rs,row)->rs.getObject(1,UUID.class));
        return ids.stream().map(id -> find("id=:id",Map.of("id",id)).getFirst()).toList();
    }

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
                r.getInt("captured_hold_minutes"),r.getInt("captured_refund_minutes"),seats,
                json.readValue(r.getString("concessions"), new tools.jackson.core.type.TypeReference<List<CheckoutConcessions.Line>>() {}),
                r.getInt("concessions_revision"));
        });
    }
}
