package com.se113.movie_ticket_ms.modules.tickets.application;

import com.se113.movie_ticket_ms.modules.tickets.infrastructure.CustomerTicketRepository;
import com.se113.movie_ticket_ms.modules.tickets.infrastructure.TicketQrTokens;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Call after the workflow authorizes access to the paid Booking. */
@Service
public class IssuedTickets {
    private final CustomerTicketRepository repository;
    private final TicketQrTokens tokens;
    private final JsonMapper json = JsonMapper.builder().build();

    public IssuedTickets(CustomerTicketRepository repository, TicketQrTokens tokens) {
        this.repository = repository;
        this.tokens = tokens;
    }

    public record Printable(UUID id, UUID bookingId, String buyerName, JsonNode details,
        int admittedCount, String qrToken) {}

    public Optional<Printable> printable(UUID booking) {
        return repository.forBooking(booking).map(ticket -> new Printable(ticket.id(), booking, ticket.customerName(),
            json.readTree(ticket.details()), ticket.admittedCount(),
            tokens.recover(ticket.ciphertext(),ticket.keyVersion(),ticket.tokenHash())));
    }

    public Optional<String> hash(UUID booking) {
        return repository.forBooking(booking).map(CustomerTicketRepository.StoredTicket::tokenHash);
    }

    public boolean exists(UUID booking) {
        return repository.forBooking(booking).isPresent();
    }
}
