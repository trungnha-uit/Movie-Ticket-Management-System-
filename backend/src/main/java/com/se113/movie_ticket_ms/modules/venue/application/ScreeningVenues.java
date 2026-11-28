package com.se113.movie_ticket_ms.modules.venue.application;

import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** Configured hierarchy and physical-seat contract owned by Venue. */
@Service
public class ScreeningVenues {
    public record SeatLabel(String code,String row,int column) {}
    public Map<UUID,SeatLabel> seatLabels(UUID hall){
        var result=new HashMap<UUID,SeatLabel>();
        jdbc.query("select s.id,s.seat_code,p.row_label,p.column_number from movie_app.seats s join movie_app.seat_layout_positions p on p.id=s.seat_layout_position_id where s.hall_id=:id",
            Map.of("id",hall),(org.springframework.jdbc.core.RowCallbackHandler)r->result.put(r.getObject(1,UUID.class),new SeatLabel(r.getString(2),r.getString(3),r.getInt(4))));
        return result;
    }
    public record Hall(UUID id,UUID cinemaId,UUID locationId,String name,String cinemaName,String locationName) {}
    private final NamedParameterJdbcTemplate jdbc;
    public ScreeningVenues(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public Map<UUID,Hall> read(Collection<UUID> ids,boolean lock) {
        var result=new LinkedHashMap<UUID,Hall>();
        if(!ids.isEmpty())jdbc.query("""
            select h.id,h.cinema_id,c.location_id,h.name,c.name cinema_name,l.name location_name
            from movie_app.halls h join movie_app.cinemas c on c.id=h.cinema_id join movie_app.locations l on l.id=c.location_id
            where h.id in (:ids) order by h.id
            """+(lock?" for update of h":""),Map.of("ids",ids),(org.springframework.jdbc.core.RowCallbackHandler)rs->{
                UUID id=rs.getObject("id",UUID.class);result.put(id,new Hall(id,rs.getObject("cinema_id",UUID.class),rs.getObject("location_id",UUID.class),rs.getString("name"),rs.getString("cinema_name"),rs.getString("location_name")));
            });
        return result;
    }
    public List<UUID> seatIds(UUID hall) {
        return jdbc.query("select id from movie_app.seats where hall_id=:hall order by id",Map.of("hall",hall),(rs,n)->rs.getObject(1,UUID.class));
    }
    public List<UUID> halls(UUID location,UUID cinema) {
        var params=new HashMap<String,Object>();String filter="";
        if(location!=null){filter+=" and c.location_id=:location";params.put("location",location);}
        if(cinema!=null){filter+=" and c.id=:cinema";params.put("cinema",cinema);}
        return jdbc.query("select h.id from movie_app.halls h join movie_app.cinemas c on c.id=h.cinema_id where true"+filter+" order by h.id",params,(rs,n)->rs.getObject(1,UUID.class));
    }
}
