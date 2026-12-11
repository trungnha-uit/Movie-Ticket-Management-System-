package com.se113.movie_ticket_ms.modules.booking.application;

import java.math.BigDecimal;
import java.util.List;

public final class CheckoutConcessions {
    public record Item(String id, String name, BigDecimal price) {}
    public record Choice(String id, int quantity) {}
    public record Line(String id, String name, BigDecimal price, int quantity) {}
    public record Update(int revision, List<Choice> items) {}

    public static final List<Item> MENU = List.of(
        new Item("popcorn", "Truffle Popcorn", new BigDecimal("60000")),
        new Item("champagne", "Champagne Combo", new BigDecimal("210000"))
    );

    private CheckoutConcessions() {}

    public static List<Line> quote(Update update) {
        if (update == null || update.items() == null || update.revision() < 0 || update.items().size() > MENU.size()
                || update.items().stream().anyMatch(item -> item == null || item.quantity() < 1 || item.quantity() > 10)
                || update.items().stream().map(Choice::id).distinct().count() != update.items().size()) {
            throw new SeatHolds.Invalid("Choose up to 10 of each available concession.");
        }
        var lines = MENU.stream().flatMap(item -> update.items().stream().filter(choice -> item.id().equals(choice.id()))
            .map(choice -> new Line(item.id(), item.name(), item.price(), choice.quantity()))).toList();
        if (lines.size() != update.items().size()) throw new SeatHolds.Invalid("Choose an available concession.");
        return lines;
    }
}
