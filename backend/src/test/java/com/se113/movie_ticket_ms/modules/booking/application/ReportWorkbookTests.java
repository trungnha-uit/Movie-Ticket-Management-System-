package com.se113.movie_ticket_ms.modules.booking.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class ReportWorkbookTests {
    @Test void workbookPreservesVersionAmountsAndFormulaLikeReferencesAsText() throws Exception {
        var actor = UUID.randomUUID();
        var cinema = UUID.randomUUID();
        var id = UUID.randomUUID();
        var cutoff = Instant.parse("2026-12-01T02:45:00Z");
        var input = new ProfitReports.Input(UUID.randomUUID(), cinema, "source", 1, "B",
            new BigDecimal("100.25"), LocalDate.parse("2026-11-09"), "=1+1", actor,
            OffsetDateTime.parse("2026-11-30T12:00:00Z"));
        var report = new ProfitReports.Profit(cinema, YearMonth.of(2026, 11), Map.of("I", new BigDecimal("-300.25")),
            List.of(), List.of(input), List.of(), Map.of(), List.of());
        var views = mock(ReportViews.class);
        when(views.retrieve(actor, id)).thenReturn(new ReportViews.Saved(actor, new ReportViews.View<>(id, 1, cutoff, report),
            Map.of(cinema, "+Cinema"), cutoff.plusSeconds(60)));

        var workbook = new ReportWorkbook(views).export(actor, id);
        try (var result = new XSSFWorkbook(new ByteArrayInputStream(workbook))) {
            var summary = result.getSheet("Summary");
            assertEquals(id.toString(), summary.getRow(0).getCell(1).getStringCellValue());
            assertEquals(cutoff.toString(), summary.getRow(2).getCell(1).getStringCellValue());
            assertEquals(-300.25, summary.getRow(8).getCell(1).getNumericCellValue());
            var reference = result.getSheet("External inputs").getRow(1).getCell(7);
            assertEquals(CellType.STRING, reference.getCellType());
            assertEquals("=1+1", reference.getStringCellValue());
        }
        verify(views).retrieve(actor, id);
    }
}
