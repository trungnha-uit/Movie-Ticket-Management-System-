package com.se113.movie_ticket_ms.modules.scheduling.infrastructure;

import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PublicShowtimeRepository {
    private final NamedParameterJdbcTemplate jdbc;
    private final ShowtimeRepository showtimes;
    public PublicShowtimeRepository(NamedParameterJdbcTemplate jdbc,ShowtimeRepository showtimes){this.jdbc=jdbc;this.showtimes=showtimes;}
    public Instant serverTime(){return jdbc.getJdbcTemplate().queryForObject("select clock_timestamp()",java.sql.Timestamp.class).toInstant();}
    public List<ShowtimeRepository.Stored> list(UUID movie,List<UUID> halls,Instant from,Instant until,Instant now,int size,long offset){
        if(halls.isEmpty())return List.of();
        var params=params(movie,halls,from,until,now);params.put("size",size);params.put("offset",offset);
        return jdbc.query("select * from movie_app.showtimes"+FILTER+" order by starts_at,id limit :size offset :offset",params,ShowtimeRepository.ROW);
    }
    public long count(UUID movie,List<UUID> halls,Instant from,Instant until,Instant now){
        if(halls.isEmpty())return 0;
        return jdbc.queryForObject("select count(*) from movie_app.showtimes"+FILTER,params(movie,halls,from,until,now),Long.class);
    }
    public ShowtimeRepository.Stored find(UUID id){return showtimes.find(id,false).orElse(null);}
    private static final String FILTER=" where movie_id=:movie and hall_id in (:halls) and status='PUBLISHED' and starts_at>cast(:now as timestamptz) and starts_at>=cast(:from as timestamptz) and starts_at<cast(:until as timestamptz)";
    private HashMap<String,Object> params(UUID movie,List<UUID> halls,Instant from,Instant until,Instant now){
        return new HashMap<>(Map.of("movie",movie,"halls",halls,"from",from.toString(),"until",until.toString(),"now",now.toString()));
    }
}
