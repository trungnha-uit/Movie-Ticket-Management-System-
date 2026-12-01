package com.se113.movie_ticket_ms.modules.venue.infrastructure;

import com.se113.movie_ticket_ms.modules.venue.application.VenueManagement.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class VenueManagementRepository {
    private final JdbcTemplate jdbc;
    public VenueManagementRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    private static final RowMapper<Location> LOCATION=(rs,n)->new Location(rs.getObject("id",UUID.class),rs.getString("name"),rs.getString("code"));
    private static final RowMapper<Cinema> CINEMA=(rs,n)->new Cinema(rs.getObject("id",UUID.class),rs.getObject("location_id",UUID.class),rs.getString("name"),rs.getString("address"),rs.getInt("check_in_opens_before_minutes"),rs.getInt("check_in_closes_after_minutes"));
    private static final String HALL="select h.*, (select count(*) from movie_app.seats s where s.hall_id=h.id) as seat_count from movie_app.halls h ";
    private static final RowMapper<Hall> ROOM=(rs,n)->new Hall(rs.getObject("id",UUID.class),rs.getObject("cinema_id",UUID.class),rs.getObject("seat_layout_id",UUID.class),rs.getString("name"),rs.getTimestamp("layout_locked_at")==null?null:rs.getTimestamp("layout_locked_at").toInstant(),rs.getInt("seat_count"));
    public List<Location> locations() { return jdbc.query("select * from movie_app.locations order by name,id",LOCATION); }
    public List<Cinema> cinemas(UUID location) { return location==null?jdbc.query("select * from movie_app.cinemas order by name,id",CINEMA):jdbc.query("select * from movie_app.cinemas where location_id=? order by name,id",CINEMA,location); }
    public List<Hall> halls(UUID cinema) { return cinema==null?jdbc.query(HALL+"order by h.name,h.id",ROOM):jdbc.query(HALL+"where cinema_id=? order by h.name,h.id",ROOM,cinema); }
    public List<UUID> hallsAtLocation(UUID location) { return jdbc.query("select h.id from movie_app.halls h join movie_app.cinemas c on c.id=h.cinema_id where c.location_id=?",(rs,n)->rs.getObject(1,UUID.class),location); }
    private void require(String table,UUID id) {
        if(id==null || jdbc.queryForList("select id from movie_app."+table+" where id=?",id).isEmpty()) throw new Missing();
    }
    public void requireCinema(UUID id) { require("cinemas",id); }
    public void requireLocation(UUID id) { require("locations",id); }
    public void requireLayout(UUID id) {
        require("seat_layouts",id);
        // Serialize materialization with template edits and Showtime first use.
        jdbc.queryForList("select id from movie_app.seat_layouts where id=? for update",id);
        if(jdbc.queryForObject("select count(*) from movie_app.seat_layout_positions where seat_layout_id=?",Integer.class,id)==0)
            throw new Conflict("Choose a predefined layout containing seats.");
    }
    public Hall hall(UUID id,boolean lock) {
        return jdbc.query(HALL+"where h.id=?"+(lock?" for update of h":""),ROOM,id).stream().findFirst().orElseThrow(Missing::new);
    }
    public List<Layout> layouts() {
        return jdbc.query("select id,name from movie_app.seat_layouts order by name,id",(rs,n)-> {
            UUID id=rs.getObject("id",UUID.class);
            var positions=jdbc.query("select * from movie_app.seat_layout_positions where seat_layout_id=? order by row_label,column_number",(p,i)->new Position(p.getString("seat_code"),p.getString("row_label"),p.getInt("column_number"),p.getBigDecimal("position_x"),p.getBigDecimal("position_y")),id);
            return new Layout(id,rs.getString("name"),positions);
        });
    }
    public Layout createLayout(String name, List<Position> positions) {
        UUID id = jdbc.queryForObject("insert into movie_app.seat_layouts(name) values (?) returning id",
            UUID.class, name);
        jdbc.batchUpdate("""
            insert into movie_app.seat_layout_positions
                (seat_layout_id, seat_code, row_label, column_number, position_x, position_y)
            values (?, ?, ?, ?, ?, ?)
            """, positions, positions.size(), (statement, position) -> {
                statement.setObject(1, id);
                statement.setString(2, position.seatCode());
                statement.setString(3, position.rowLabel());
                statement.setInt(4, position.columnNumber());
                statement.setBigDecimal(5, position.x());
                statement.setBigDecimal(6, position.y());
            });
        return new Layout(id, name, positions);
    }
    public Location saveLocation(UUID id,String name,String code) {
        if(id==null) id=jdbc.queryForObject("insert into movie_app.locations(name,code) values (?,?) returning id",UUID.class,name,code);
        else if(jdbc.update("update movie_app.locations set name=?,code=? where id=?",name,code,id)!=1) throw new Missing();
        return jdbc.queryForObject("select * from movie_app.locations where id=?",LOCATION,id);
    }
    public Cinema saveCinema(UUID id,UUID location,String name,String address,int opens,int closes) {
        if(id==null) id=jdbc.queryForObject("insert into movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes) values (?,?,?,?,?) returning id",UUID.class,location,name,address,opens,closes);
        else if(jdbc.update("update movie_app.cinemas set name=?,address=?,check_in_opens_before_minutes=?,check_in_closes_after_minutes=? where id=? and location_id=?",name,address,opens,closes,id,location)!=1) {
            requireCinema(id); throw new Conflict("Cinema does not belong to the selected Location.");
        }
        return jdbc.queryForObject("select * from movie_app.cinemas where id=?",CINEMA,id);
    }
    public UUID insertHall(UUID cinema,UUID layout,String name) {
        return jdbc.queryForObject("insert into movie_app.halls(cinema_id,seat_layout_id,name) values (?,?,?) returning id",UUID.class,cinema,layout,name);
    }
    public void materialize(UUID hall,UUID layout) {
        jdbc.update("insert into movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code) select ?,seat_layout_id,id,seat_code from movie_app.seat_layout_positions where seat_layout_id=?",hall,layout);
    }
    public void assign(UUID hall,UUID layout) {
        jdbc.update("delete from movie_app.seats where hall_id=?",hall);
        jdbc.update("update movie_app.halls set seat_layout_id=? where id=?",layout,hall);
        materialize(hall,layout);
    }
    public void renameHall(UUID id,String name) { jdbc.update("update movie_app.halls set name=? where id=?",name,id); }
}
