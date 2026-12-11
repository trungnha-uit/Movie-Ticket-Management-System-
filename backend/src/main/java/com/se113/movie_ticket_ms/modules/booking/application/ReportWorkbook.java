package com.se113.movie_ticket_ms.modules.booking.application;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

@Service
public class ReportWorkbook {
    private final ReportViews views;

    public ReportWorkbook(ReportViews views) {
        this.views = views;
    }

    public byte[] export(UUID actor, UUID id) throws IOException {
        var saved = views.retrieve(actor, id);
        try (var book = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            var summary = book.createSheet("Summary");
            row(summary, "Report view", saved.view().id());
            row(summary, "View version", saved.view().version());
            row(summary, "View cutoff", saved.view().cutoff());
            row(summary, "Time zone", ReportCalendar.ZONE);
            row(summary, "Currency", "VND");
            switch (saved.view().report()) {
                case BookingReports.Revenue revenue -> revenue(book, summary, revenue, saved.cinemaNames());
                case ProfitReports.Profit profit -> profit(book, summary, profit, saved.cinemaNames());
                default -> throw new IllegalStateException("Report format is unavailable.");
            }
            book.write(bytes);
            return bytes.toByteArray();
        }
    }

    private static void revenue(XSSFWorkbook book, Sheet summary, BookingReports.Revenue report, Map<UUID, String> names) {
        var filters = report.filters();
        row(summary, "Report", "BM22 revenue");
        row(summary, "From", filters.from());
        row(summary, "Through", filters.through());
        row(summary, "Cinema", cinema(names, filters.cinemaId()));
        row(summary, "Payment method", filters.method());
        row(summary, "Collected", report.gross());
        row(summary, "Refunded", report.refunds());
        row(summary, "Net revenue", report.net());
        row(summary, "Paid bookings", report.paidOrders());
        row(summary, "Average collection", report.average());
        if (filters.includeTestPayments()) row(summary, "Environment", "Local development, includes test payments");
        var sources = sourceSheet(book);
        report.lines().forEach(line -> source(sources, names, line.allocation(), line.source(), null, line.environment()));
        snapshots(book, report.snapshots(), names);
    }

    private static void profit(XSSFWorkbook book, Sheet summary, ProfitReports.Profit report, Map<UUID, String> names) {
        row(summary, "Report", "BM23 monthly profit");
        row(summary, "Month", report.month());
        row(summary, "Cinema", cinema(names, report.cinemaId()));
        report.totals().forEach((label, total) -> row(summary, label, total));
        if (!report.missing().isEmpty()) row(summary, "Missing inputs", String.join(", ", report.missing()));
        var sources = sourceSheet(book);
        var history = book.createSheet("External inputs");
        row(history, "Input ID", "Cinema", "Source key", "Revision", "Component", "Amount VND", "Occurrence date",
            "Reference", "Recorder", "Recorded at");
        report.history().forEach(input -> row(history, input.id(), cinema(names, input.cinemaId()), input.sourceKey(),
            input.revision(), input.component(), input.amountVnd(), input.occurredOn(), input.reference(),
            input.recordedBy(), input.recordedAt()));
        var inputs = report.history().stream().collect(java.util.stream.Collectors.toMap(ProfitReports.Input::id, input -> input));
        report.allocations().forEach(line -> source(sources, names, line,
            line.financialId() == null ? null : report.financialSources().get(line.financialId()),
            line.inputId() == null ? null : inputs.get(line.inputId()), line.financialId() == null ? null : "LIVE"));
        snapshots(book, report.snapshots(), names);
    }

    private static Sheet sourceSheet(XSSFWorkbook book) {
        var sheet = book.createSheet("Recognition sources");
        sheet.createFreezePane(0, 1);
        row(sheet, "Allocation ID", "Cinema", "Component", "Amount VND", "Method", "Booking",
            "Source ID", "Evidence or reference", "Occurrence", "Verified", "Recorded",
            "Original month", "Recognition month", "Posting date", "Adjustment reason", "Recorded by", "Environment");
        return sheet;
    }

    private static void source(Sheet sheet, Map<UUID, String> names, BookingReports.Allocation line,
            com.se113.movie_ticket_ms.modules.payment.application.ReportingPayments.Fact fact, ProfitReports.Input input, String environment) {
        row(sheet, line.id(), cinema(names, line.cinemaId()), line.component(), line.amountVnd(),
            fact == null ? null : fact.method(), fact == null ? null : fact.bookingId(),
            fact == null ? line.inputId() : fact.id(), fact != null ? fact.evidenceId() : input == null ? null : input.reference(),
            fact != null ? fact.occurredAt() : input == null ? null : input.occurredOn(),
            fact == null ? null : fact.verifiedAt(), line.recordedAt(), line.originalMonth(),
            line.recognitionMonth(), line.effectiveOn(), line.adjustmentReason(), input == null ? "System" : input.recordedBy(), environment);
    }

    private static void snapshots(XSSFWorkbook book, java.util.List<BookingReports.Snapshot> snapshots, Map<UUID, String> names) {
        var sheet = book.createSheet("Closed periods");
        row(sheet, "Snapshot ID", "Cinema", "Month", "Version", "Cutoff", "Closed by", "Closed at");
        snapshots.forEach(snapshot -> row(sheet, snapshot.id(), cinema(names, snapshot.cinemaId()), snapshot.month(),
            snapshot.version(), snapshot.cutoff(), snapshot.closedBy(), snapshot.closedAt()));
    }

    private static String cinema(Map<UUID, String> names, UUID id) {
        return id == null ? "All Cinemas" : names.getOrDefault(id, id.toString());
    }

    private static void row(Sheet sheet, Object... values) {
        var row = sheet.createRow(sheet.getPhysicalNumberOfRows());
        for (int index = 0; index < values.length; index++) {
            if (row.getRowNum() == 0) sheet.setColumnWidth(index, 6000);
            var value = values[index];
            if (value instanceof BigDecimal decimal && decimal.stripTrailingZeros().precision() <= 15) {
                row.createCell(index, CellType.NUMERIC).setCellValue(decimal.doubleValue());
            } else if ((value instanceof Integer || value instanceof Long) && ((Number) value).longValue() <= 999_999_999_999_999L) {
                row.createCell(index, CellType.NUMERIC).setCellValue(((Number) value).doubleValue());
            } else if (value != null) {
                // Text cells never interpret formula prefixes from external references or Cinema names.
                row.createCell(index, CellType.STRING).setCellValue(value.toString());
            }
        }
    }
}
