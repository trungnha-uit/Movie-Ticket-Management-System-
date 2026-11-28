package com.se113.movie_ticket_ms.modules.scheduling.infrastructure;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AdminScreeningRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public AdminScreeningRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    public Map<UUID, UUID> movieIds(Collection<UUID> ids) {
        Map<UUID, UUID> result = new HashMap<>();
        if (!ids.isEmpty()) jdbc.query("select id, movie_id from movie_app.showtimes where id in (:ids)",
            Map.of("ids", ids), rs -> { result.put(rs.getObject("id", UUID.class), rs.getObject("movie_id", UUID.class)); });
        return result;
    }
    public Map<com.se113.movie_ticket_ms.modules.scheduling.application.AdminScreenings.Revision,UUID> movieIdsAtRevision(
            Collection<com.se113.movie_ticket_ms.modules.scheduling.application.AdminScreenings.Revision> revisions){
        var result=new HashMap<com.se113.movie_ticket_ms.modules.scheduling.application.AdminScreenings.Revision,UUID>();
        if(revisions.isEmpty())return result;
        var params=new HashMap<String,Object>();var filter=new java.util.StringJoiner(" or ");int index=0;
        for(var revision:revisions){filter.add("(showtime_id=:id"+index+" and version=:v"+index+")");params.put("id"+index,revision.showtimeId());params.put("v"+index,revision.version());index++;}
        jdbc.query("select showtime_id,version,(definition->>'movie_id')::uuid movie_id from movie_app.showtime_revisions where "+filter,params,
            (org.springframework.jdbc.core.RowCallbackHandler)rs->result.put(new com.se113.movie_ticket_ms.modules.scheduling.application.AdminScreenings.Revision(rs.getObject("showtime_id",UUID.class),rs.getLong("version")),rs.getObject("movie_id",UUID.class)));
        return result;
    }
}
