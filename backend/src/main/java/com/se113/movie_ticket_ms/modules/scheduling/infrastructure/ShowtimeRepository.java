package com.se113.movie_ticket_ms.modules.scheduling.infrastructure;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ShowtimeRepository {
    public record Stored(UUID id,UUID movieId,UUID hallId,Instant startsAt,Instant endsAt,Instant bufferEndsAt,
        BigDecimal basePrice,String currency,String status,long settingsVersion,int capturedBufferMinutes,long version) {}
    private final NamedParameterJdbcTemplate jdbc;
    public ShowtimeRepository(NamedParameterJdbcTemplate jdbc){this.jdbc=jdbc;}
    private static final RowMapper<Stored> ROW=(rs,n)->new Stored(rs.getObject("id",UUID.class),rs.getObject("movie_id",UUID.class),rs.getObject("hall_id",UUID.class),
        rs.getTimestamp("starts_at").toInstant(),rs.getTimestamp("ends_at").toInstant(),rs.getTimestamp("buffer_ends_at").toInstant(),rs.getBigDecimal("base_price"),rs.getString("currency"),rs.getString("status"),rs.getLong("settings_version_id"),rs.getInt("captured_movie_gap"),rs.getLong("version"));
    public Optional<Stored> find(UUID id,boolean lock){return jdbc.query("select * from movie_app.showtimes where id=:id"+(lock?" for update":""),Map.of("id",id),ROW).stream().findFirst();}
    public void lockMutation(UUID id){
        jdbc.queryForList("select pg_advisory_xact_lock(movie_app.showtime_lock_key(:id))",Map.of("id",id));
    }
    public UUID insert(UUID movie,UUID hall,Instant starts,BigDecimal price,String status){
        return jdbc.queryForObject("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price,status) values (:movie,:hall,cast(:starts as timestamptz),:price,:status) returning id",
            Map.of("movie",movie,"hall",hall,"starts",starts.toString(),"price",price,"status",status),UUID.class);
    }
    public void edit(UUID id,UUID movie,UUID hall,Instant starts,BigDecimal price,String status){
        jdbc.update("update movie_app.showtimes set movie_id=:movie,hall_id=:hall,starts_at=cast(:starts as timestamptz),base_price=:price,status=:status where id=:id",
            Map.of("id",id,"movie",movie,"hall",hall,"starts",starts.toString(),"price",price,"status",status));
    }
    public void remove(UUID id){jdbc.update("update movie_app.showtimes set status='REMOVED' where id=:id",Map.of("id",id));}
    public List<Stored> conflicts(UUID hall,Instant starts,Instant bufferedEnd,UUID excluding){
        var params=new HashMap<String,Object>(Map.of("hall",hall,"start",starts.toString(),"finish",bufferedEnd.toString()));
        String filter="";if(excluding!=null){filter=" and id<>:excluding";params.put("excluding",excluding);}
        return jdbc.query("""
            select * from movie_app.showtimes where hall_id=:hall and status<>'REMOVED'
              and starts_at<cast(:finish as timestamptz) and buffer_ends_at>cast(:start as timestamptz)
            """+filter+" order by starts_at,id limit 20",params,ROW);
    }
    public List<Stored> list(List<UUID> halls,UUID movie,Instant from,Instant until,int size,long offset){
        if(halls!=null&&halls.isEmpty())return List.of();
        var params=new HashMap<String,Object>();String filter=filter(halls,movie,from,until,params);
        params.put("size",size);params.put("offset",offset);
        return jdbc.query("select * from movie_app.showtimes where true"+filter+" order by starts_at,id limit :size offset :offset",params,ROW);
    }
    public long count(List<UUID> halls,UUID movie,Instant from,Instant until){
        if(halls!=null&&halls.isEmpty())return 0;
        var params=new HashMap<String,Object>();return jdbc.queryForObject("select count(*) from movie_app.showtimes where true"+filter(halls,movie,from,until,params),params,Long.class);
    }
    private String filter(List<UUID> halls,UUID movie,Instant from,Instant until,Map<String,Object> params){
        String filter="";
        if(halls!=null){filter+=" and hall_id in (:halls)";params.put("halls",halls);}
        if(movie!=null){filter+=" and movie_id=:movie";params.put("movie",movie);}
        if(from!=null){filter+=" and starts_at>=cast(:from as timestamptz) and starts_at<cast(:until as timestamptz)";params.put("from",from.toString());params.put("until",until.toString());}
        return filter;
    }
}
