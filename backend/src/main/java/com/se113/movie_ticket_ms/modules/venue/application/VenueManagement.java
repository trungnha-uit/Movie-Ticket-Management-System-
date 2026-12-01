package com.se113.movie_ticket_ms.modules.venue.application;

import com.se113.movie_ticket_ms.modules.venue.infrastructure.VenueManagementRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class VenueManagement {
    public record Location(UUID id,String name,String code) {}
    public record Cinema(UUID id,UUID locationId,String name,String address,int opensBeforeMinutes,int closesAfterMinutes) {}
    public record Hall(UUID id,UUID cinemaId,UUID layoutId,String name,Instant layoutLockedAt,int seatCount) {}
    public record Position(String seatCode,String rowLabel,int columnNumber,BigDecimal x,BigDecimal y) {}
    public record Layout(UUID id,String name,List<Position> positions) {}
    public record LocationInput(String name,String code) {}
    public record CinemaInput(UUID locationId,String name,String address,BigDecimal opensBeforeMinutes,BigDecimal closesAfterMinutes) {}
    public record HallInput(UUID cinemaId,UUID layoutId,String name) {}
    public record LayoutInput(UUID cinemaId,UUID layoutId) {}
    public record CreateLayoutInput(String name,List<String> seats) {}
    public record Snapshot(List<Location> locations,List<Cinema> cinemas,List<Hall> halls,List<Layout> layouts) {}
    public static class Invalid extends RuntimeException { public Invalid(String message) { super(message); } }
    public static class Missing extends RuntimeException {}
    public static class Conflict extends RuntimeException { public Conflict(String message) { super(message); } }
    private final VenueManagementRepository repository;
    public VenueManagement(VenueManagementRepository repository) { this.repository=repository; }
    public static String text(String value,int max,String field) {
        if(value==null || value.isBlank() || value.indexOf('\0')>=0 || value.strip().length()>max)
            throw new Invalid(field+" is required (up to "+max+" characters).");
        return value.strip();
    }
    public static int offset(BigDecimal value) {
        try { int number=value==null ? -1 : value.intValueExact(); if(number<0) throw new ArithmeticException(); return number; }
        catch(ArithmeticException ex) { throw new Invalid("Both Cinema check-in offsets are required nonnegative whole minutes fitting int32."); }
    }
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Snapshot snapshot() { return new Snapshot(repository.locations(),repository.cinemas(null),repository.halls(null),repository.layouts()); }
    public List<Location> locations() { return repository.locations(); }
    public List<Cinema> cinemas(UUID location) { return repository.cinemas(location); }
    public List<Hall> halls(UUID cinema) { repository.requireCinema(cinema); return repository.halls(cinema); }
    public List<Layout> layouts() { return repository.layouts(); }
    @Transactional
    public Layout createLayout(CreateLayoutInput input) {
        String name = text(input.name(), 200, "Layout name");
        var seats = input.seats();
        if (seats == null || seats.isEmpty() || seats.size() > 169)
            throw new Invalid("Select between 1 and 169 seats.");

        var uniqueSeats = new HashSet<String>();
        var positions = new ArrayList<Position>();
        for (String code : seats) {
            if (code == null || !code.matches("[A-M](?:[1-9]|1[0-3])") || !uniqueSeats.add(code))
                throw new Invalid("Choose distinct seats in rows A–M and columns 1–13.");
            String row = code.substring(0, 1);
            int column = Integer.parseInt(code.substring(1));
            positions.add(new Position(code, row, column, BigDecimal.valueOf(column - 1),
                BigDecimal.valueOf(code.charAt(0) - 'A')));
        }
        positions.sort(Comparator.comparing(Position::rowLabel).thenComparingInt(Position::columnNumber));
        return repository.createLayout(name, positions);
    }
    public List<UUID> hallsAtLocation(UUID location) { return repository.hallsAtLocation(location); }
    @Transactional public Location saveLocation(UUID id,LocationInput input) {
        return repository.saveLocation(id,text(input.name(),200,"Location name"),text(input.code(),80,"Location code"));
    }
    @Transactional public Cinema saveCinema(UUID id,CinemaInput input) {
        String name=text(input.name(),200,"Cinema name"),address=text(input.address(),1000,"Cinema address");
        int opens=offset(input.opensBeforeMinutes()),closes=offset(input.closesAfterMinutes());
        repository.requireLocation(input.locationId());
        return repository.saveCinema(id,input.locationId(),name,address,opens,closes);
    }
    @Transactional public Hall createHall(HallInput input) {
        String name=text(input.name(),200,"Hall name");
        repository.requireCinema(input.cinemaId()); repository.requireLayout(input.layoutId());
        UUID id=repository.insertHall(input.cinemaId(),input.layoutId(),name);
        repository.materialize(id,input.layoutId());
        return repository.hall(id,false);
    }
    @Transactional public Hall assign(UUID id,LayoutInput input) {
        Hall hall=repository.hall(id,true);
        if(!hall.cinemaId().equals(input.cinemaId())) throw new Conflict("Hall does not belong to the selected Cinema.");
        if(hall.layoutId().equals(input.layoutId())) return hall;
        if(hall.layoutLockedAt()!=null) throw new Conflict("Hall layout is permanently locked after its first Showtime.");
        repository.requireLayout(input.layoutId());
        repository.assign(id,input.layoutId());
        return repository.hall(id,false);
    }
    @Transactional public Hall renameHall(UUID id,UUID cinema,String name) {
        Hall hall=repository.hall(id,true);
        if(!hall.cinemaId().equals(cinema)) throw new Conflict("Hall does not belong to the selected Cinema.");
        repository.renameHall(id,text(name,200,"Hall name")); return repository.hall(id,false);
    }
}
