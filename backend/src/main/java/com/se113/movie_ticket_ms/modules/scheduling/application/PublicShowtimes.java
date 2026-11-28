package com.se113.movie_ticket_ms.modules.scheduling.application;

import com.se113.movie_ticket_ms.modules.booking.application.ScreeningAvailability;
import com.se113.movie_ticket_ms.modules.catalog.application.ScreeningMovies;
import com.se113.movie_ticket_ms.modules.venue.application.ScreeningVenues;
import com.se113.movie_ticket_ms.modules.scheduling.infrastructure.PublicShowtimeRepository;
import com.se113.movie_ticket_ms.modules.scheduling.infrastructure.ShowtimeRepository.Stored;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
public class PublicShowtimes {
    public record Screening(UUID id,UUID movieId,String movieTitle,UUID locationId,String locationName,
        UUID cinemaId,String cinemaName,UUID hallId,String hallName,Instant startsAt,Instant endsAt,
        String basePrice,String currency,ScreeningAvailability.Availability availability) {}
    public record Page(List<Screening> items,long total,int page,int size,Instant serverTime) {}
    public record Detail(Screening screening,Instant serverTime) {}
    public static class Missing extends RuntimeException {}
    public static class Invalid extends RuntimeException {}
    private static final ZoneId VIETNAM=ZoneId.of("Asia/Ho_Chi_Minh");
    private final PublicShowtimeRepository repository;
    private final ScreeningMovies movies;
    private final ScreeningVenues venues;
    private final ScreeningAvailability availability;
    public PublicShowtimes(PublicShowtimeRepository repository,ScreeningMovies movies,ScreeningVenues venues,ScreeningAvailability availability){
        this.repository=repository;this.movies=movies;this.venues=venues;this.availability=availability;
    }
    public Page list(UUID movie,UUID location,UUID cinema,LocalDate on,int page,int size){
        if(movie==null||page<0||size<1||size>100)throw new Invalid();
        var film=active(movie);var now=repository.serverTime();
        LocalDate day=on==null?now.atZone(VIETNAM).toLocalDate():on;
        if(day.getYear()<1||day.getYear()>9999)throw new Invalid();
        var from=day.atStartOfDay(VIETNAM).toInstant();var until=day.plusDays(1).atStartOfDay(VIETNAM).toInstant();
        var hallIds=venues.halls(location,cinema);
        var rows=repository.list(movie,hallIds,from,until,now,size,(long)page*size);
        var ids=rows.stream().map(Stored::id).toList();
        var halls=venues.read(rows.stream().map(Stored::hallId).distinct().toList(),false);
        var counts=availability.read(ids);
        return new Page(rows.stream().map(row->view(row,film,halls.get(row.hallId()),counts.get(row.id()))).toList(),
            repository.count(movie,hallIds,from,until,now),page,size,now);
    }
    public Detail details(UUID id){
        var now=repository.serverTime();var row=repository.find(id);
        if(row==null||!row.status().equals("PUBLISHED")||!row.startsAt().isAfter(now))throw new Missing();
        var film=active(row.movieId());
        return new Detail(view(row,film,venues.read(List.of(row.hallId()),false).get(row.hallId()),availability.read(List.of(id)).get(id)),now);
    }
    private ScreeningMovies.Movie active(UUID id){
        var film=movies.read(List.of(id),false).get(id);
        if(film==null||!film.status().equals("ACTIVE"))throw new Missing();return film;
    }
    private Screening view(Stored row,ScreeningMovies.Movie film,ScreeningVenues.Hall hall,ScreeningAvailability.Availability counts){
        if(counts==null)counts=new ScreeningAvailability.Availability(0,0,0,0,"TEMPORARILY_UNAVAILABLE");
        return new Screening(row.id(),row.movieId(),film.title(),hall.locationId(),hall.locationName(),hall.cinemaId(),hall.cinemaName(),
            hall.id(),hall.name(),row.startsAt(),row.endsAt(),row.basePrice().toPlainString(),row.currency(),counts);
    }
}
