package com.se113.movie_ticket_ms.modules.booking.application;

import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** Read-only Booking contract. No buyer identities and no speculative hold release. */
@Service
public class ScreeningAvailability {
    public record Availability(long total,long available,long held,long booked,String status) {}
    private final NamedParameterJdbcTemplate jdbc;
    public ScreeningAvailability(NamedParameterJdbcTemplate jdbc){this.jdbc=jdbc;}
    public Map<UUID,Availability> read(Collection<UUID> ids){
        var result=new HashMap<UUID,Availability>();
        if(ids.isEmpty())return result;
        jdbc.query("""
            select showtime_id,count(*) total,
              count(*) filter(where state='AVAILABLE') available,
              count(*) filter(where state='HELD') held,
              count(*) filter(where state='BOOKED') booked
            from movie_app.showtime_seats where showtime_id in (:ids) group by showtime_id
            """,Map.of("ids",ids),(org.springframework.jdbc.core.RowCallbackHandler)rs->{
                long total=rs.getLong("total"),available=rs.getLong("available"),held=rs.getLong("held"),booked=rs.getLong("booked");
                result.put(rs.getObject("showtime_id",UUID.class),new Availability(total,available,held,booked,
                    total>0&&booked==total?"SOLD_OUT":available>0?"AVAILABLE":"TEMPORARILY_UNAVAILABLE"));
            });
        return result;
    }
}
