package com.se113.movie_ticket_ms.modules.scheduling.application;

import com.se113.movie_ticket_ms.modules.booking.application.BookingSettings;
import com.se113.movie_ticket_ms.modules.booking.application.ScreeningInventory;
import com.se113.movie_ticket_ms.modules.payment.application.ScreeningPayments;
import com.se113.movie_ticket_ms.modules.catalog.application.ScreeningMovies;
import com.se113.movie_ticket_ms.modules.venue.application.ScreeningVenues;
import com.se113.movie_ticket_ms.modules.scheduling.infrastructure.ShowtimeRepository;
import com.se113.movie_ticket_ms.modules.scheduling.infrastructure.ShowtimeRepository.Stored;
import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class Showtimes {
    public record Input(UUID movieId,UUID locationId,UUID cinemaId,UUID hallId,OffsetDateTime startsAt,
        BigDecimal basePrice,String status,BigDecimal expectedVersion) {}
    public record VersionInput(BigDecimal expectedVersion) {}
    public record Showtime(UUID id,UUID movieId,String movieTitle,UUID locationId,String locationName,UUID cinemaId,
        String cinemaName,UUID hallId,String hallName,Instant startsAt,Instant endsAt,Instant bufferEndsAt,
        String basePrice,String currency,String status,long settingsVersion,int capturedBufferMinutes,long version) {}
    public record Page(List<Showtime> items,long total,int page,int size) {}
    public static class Invalid extends RuntimeException {public Invalid(String message){super(message);}}
    public static class Missing extends RuntimeException {}
    public static class Conflict extends RuntimeException {public Conflict(String message){super(message);}}
    public record ConflictDetail(UUID id,UUID movieId,UUID hallId,Instant startsAt,Instant endsAt,Instant bufferEndsAt) {}
    public static class Overlap extends Conflict {
        private final List<ConflictDetail> conflicts;
        public Overlap(List<Stored> rows){super("Showtime overlaps an existing screening or its captured buffer.");conflicts=rows.stream().map(r->new ConflictDetail(r.id(),r.movieId(),r.hallId(),r.startsAt(),r.endsAt(),r.bufferEndsAt())).toList();}
        public List<ConflictDetail> conflicts(){return conflicts;}
    }
    private final ShowtimeRepository repository;
    private final ScreeningMovies movies;
    private final ScreeningVenues venues;
    private final BookingSettings settings;
    private final ScreeningInventory inventory;
    private final ScreeningPayments payments;
    public Showtimes(ShowtimeRepository repository,ScreeningMovies movies,ScreeningVenues venues,BookingSettings settings,ScreeningInventory inventory,ScreeningPayments payments){
        this.repository=repository;this.movies=movies;this.venues=venues;this.settings=settings;this.inventory=inventory;this.payments=payments;
    }
    static long version(BigDecimal value){
        try {long number=value==null?0:value.longValueExact();if(number<1)throw new ArithmeticException();return number;}
        catch(ArithmeticException ex){throw new Invalid("A positive whole expectedVersion is required.");}
    }
    private BigDecimal validate(Input input,boolean create){
        if(input==null||input.movieId()==null||input.locationId()==null||input.cinemaId()==null||input.hallId()==null||input.startsAt()==null)
            throw new Invalid("Movie, Location, Cinema, Hall and an offset-qualified start time are required.");
        if(!List.of("DRAFT","PUBLISHED").contains(Objects.toString(input.status(),""))&&!("REMOVED".equals(input.status())&&!create))throw new Invalid("Choose a valid Showtime status.");
        if(input.startsAt().getNano()%1000!=0)throw new Invalid("Start time must fit PostgreSQL microsecond precision.");
        try {var amount=input.basePrice().setScale(2,RoundingMode.UNNECESSARY);if(amount.signum()<=0||amount.precision()>14)throw new ArithmeticException();return amount;}
        catch(ArithmeticException|NullPointerException ex){throw new Invalid("Price must be positive VND with at most two decimal places and fit numeric(14,2).");}
    }
    private ScreeningMovies.Movie movie(Map<UUID,ScreeningMovies.Movie> found,UUID id){var movie=found.get(id);if(movie==null)throw new Missing();return movie;}
    private ScreeningVenues.Hall hall(Map<UUID,ScreeningVenues.Hall> found,UUID id){var hall=found.get(id);if(hall==null)throw new Missing();return hall;}
    private void hierarchy(Input input,ScreeningVenues.Hall hall){
        if(!hall.cinemaId().equals(input.cinemaId())||!hall.locationId().equals(input.locationId()))throw new Invalid("Hall/Cinema/Location must belong to the same configured hierarchy.");
    }
    private void times(Input input,int duration,int buffer,Stored original){
        try {
            Instant end=original!=null&&original.movieId().equals(input.movieId())&&original.startsAt().equals(input.startsAt().toInstant())
                ?original.endsAt():BookingSettings.addMinutes(input.startsAt().toInstant(),duration);
            Instant buffered=BookingSettings.addMinutes(end,buffer);
            if(!"REMOVED".equals(input.status())){
                var conflicts=repository.conflicts(input.hallId(),input.startsAt().toInstant(),buffered,original==null?null:original.id());
                if(!conflicts.isEmpty())throw new Overlap(conflicts);
            }
        }
        catch(IllegalArgumentException ex){throw new Invalid("Start, duration and captured buffer produce an unrepresentable time.");}
    }
    @Transactional
    public Showtime create(Input input){
        BigDecimal price=validate(input,true);var cfg=settings.capture();
        var film=movie(movies.read(List.of(input.movieId()),true),input.movieId());
        if(!film.status().equals("ACTIVE"))throw new Conflict("Archived Movie cannot receive a new Showtime.");
        var hall=hall(venues.read(List.of(input.hallId()),true),input.hallId());hierarchy(input,hall);times(input,film.durationMinutes(),cfg.bufferMinutes(),null);
        UUID id=repository.insert(input.movieId(),input.hallId(),input.startsAt().toInstant(),price,input.status());
        inventory.initialize(id,hall.id(),venues.seatIds(hall.id()));
        return view(repository.find(id,false).orElseThrow(),film,hall);
    }
    @Transactional
    public Showtime edit(UUID id,Input input){
        BigDecimal price=validate(input,false);long expected=version(input.expectedVersion());
        repository.lockMutation(id);
        var before=repository.find(id,false).orElseThrow(Missing::new);
        var found=movies.read(java.util.stream.Stream.of(before.movieId(),input.movieId()).distinct().toList(),true);
        var stored=repository.find(id,true).orElseThrow(Missing::new);
        if(stored.version()!=expected||!stored.movieId().equals(before.movieId()))throw new Conflict("Showtime changed. Reload before editing.");
        assertMutable(id);
        var film=movie(found,input.movieId());
        if(!film.status().equals("ACTIVE")&&!"REMOVED".equals(input.status()))throw new Conflict("Archived Movie cannot receive or reactivate a Showtime.");
        var halls=venues.read(java.util.stream.Stream.of(stored.hallId(),input.hallId()).distinct().toList(),true);
        var hall=hall(halls,input.hallId());hierarchy(input,hall);times(input,film.durationMinutes(),stored.capturedBufferMinutes(),stored);
        boolean moved=!stored.hallId().equals(input.hallId());if(moved)inventory.clearUnused(id);
        repository.edit(id,input.movieId(),input.hallId(),input.startsAt().toInstant(),price,input.status());
        if(moved)inventory.initialize(id,hall.id(),venues.seatIds(hall.id()));
        return view(repository.find(id,false).orElseThrow(),film,hall);
    }
    @Transactional
    public Showtime remove(UUID id,VersionInput input){
        long expected=version(input==null?null:input.expectedVersion());
        repository.lockMutation(id);
        var before=repository.find(id,false).orElseThrow(Missing::new);
        var found=movies.read(List.of(before.movieId()),true);
        var stored=repository.find(id,true).orElseThrow(Missing::new);
        if(!stored.movieId().equals(before.movieId()))throw new Conflict("Showtime changed. Reload before removing.");
        if(!"REMOVED".equals(stored.status())){
            if(stored.version()!=expected)throw new Conflict("Showtime changed. Reload before removing.");
            assertMutable(id);repository.remove(id);
        }
        return view(repository.find(id,false).orElseThrow(),movie(found,stored.movieId()),hall(venues.read(List.of(stored.hallId()),false),stored.hallId()));
    }
    private void assertMutable(UUID id){
        inventory.assertMutable(id);
        if(payments.hasUnresolved(inventory.bookingIds(id)))throw new Conflict("Showtime has a CREATED, PENDING or UNKNOWN payment requiring resolution.");
    }
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Page list(UUID location,UUID cinema,UUID movie,LocalDate date,int page,int size){
        if(page<0||size<1||size>100)throw new Invalid("Page must be nonnegative and size must be 1-100.");
        Instant from=null,until=null;
        if(date!=null)try {from=date.atStartOfDay(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();until=date.plusDays(1).atStartOfDay(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();}
        catch(DateTimeException ex){throw new Invalid("The selected date cannot be represented.");}
        List<UUID> halls=location==null&&cinema==null?null:venues.halls(location,cinema);
        var rows=repository.list(halls,movie,from,until,size,(long)page*size);
        var films=movies.read(rows.stream().map(Stored::movieId).distinct().toList(),false);
        var rooms=venues.read(rows.stream().map(Stored::hallId).distinct().toList(),false);
        return new Page(rows.stream().map(row->view(row,movie(films,row.movieId()),hall(rooms,row.hallId()))).toList(),repository.count(halls,movie,from,until),page,size);
    }
    public static Showtime view(Stored row,ScreeningMovies.Movie movie,ScreeningVenues.Hall hall){
        return new Showtime(row.id(),row.movieId(),movie.title(),hall.locationId(),hall.locationName(),hall.cinemaId(),hall.cinemaName(),row.hallId(),hall.name(),
            row.startsAt(),row.endsAt(),row.bufferEndsAt(),row.basePrice().toPlainString(),row.currency(),row.status(),row.settingsVersion(),row.capturedBufferMinutes(),row.version());
    }
}
