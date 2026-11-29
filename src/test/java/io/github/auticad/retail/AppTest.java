package io.github.auticad.retail;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.io.ConsoleIO;
import io.github.auticad.retail.model.Sale;
import io.github.auticad.retail.service.RainImpact;
import io.github.auticad.retail.service.WeatherSalesAnalysis;
import io.github.auticad.retail.source.CsvSalesSource;
import io.github.auticad.retail.weather.City;
import io.github.auticad.retail.weather.WeatherClient;
import io.github.auticad.retail.weather.WeatherException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Il menu pilotato da un input scritto a mano, senza rete e senza database:
 * il meteo arriva da un file, il database è una porta chiusa.
 */
class AppTest {

    private static final LocalDate OGGI = LocalDate.of(2026, 11, 10);       // l'archivio meteo arriva fino a ieri
    private static final Db DB_SPENTO = new Db("jdbc:postgresql://127.0.0.1:1/retail", "u", "p");

    private static WeatherClient meteoDaFile(AtomicInteger chiamate) {
        String json;
        try (InputStream in = AppTest.class.getResourceAsStream("/weather-monza-2026-11.json")) {
            json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return new WeatherClient(uri -> {
            chiamate.incrementAndGet();
            return json;
        }, WeatherClient.defaultMapper());
    }

    private static WeatherClient meteoGuasto() {
        return new WeatherClient(uri -> {
            throw new WeatherException("HTTP 503: servizio sovraccarico", 503, null);
        }, WeatherClient.defaultMapper());
    }

    /** Esegue il menu con l'input dato e restituisce tutto ciò che è stato stampato. */
    private static String esegui(String input, Db db, WeatherClient meteo) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ConsoleIO io = new ConsoleIO(new Scanner(input), new PrintStream(buffer, true, StandardCharsets.UTF_8));
        new App(io, OGGI, Path.of("data", "sales.csv"), db, meteo).run();
        return buffer.toString(StandardCharsets.UTF_8);
    }

    // ----- voce 12: vendite e meteo -----

    @Test
    void menuListsTheNewEntries() {
        String out = esegui("0\n", DB_SPENTO, meteoGuasto());
        assertTrue(out.contains("12) Vendite e meteo"));
        assertTrue(out.contains("13) Sorgente dati"));
        assertTrue(out.contains("14) Importa il CSV nel database"));
        assertTrue(out.contains("15) Analisi calcolate dal database"));
    }

    @Test
    void rainAndSalesMatchTheDirectCalculation() throws Exception {
        List<Sale> vendite = new CsvSalesSource(Path.of("data", "sales.csv")).load();
        var meteo = meteoDaFile(new AtomicInteger());
        var giorni = meteo.daily(new City("Monza", 45.58, 9.27), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 9));
        RainImpact atteso = WeatherSalesAnalysis.rainImpact(vendite, "S1", YearMonth.of(2026, 11), giorni);
        assertEquals(3, atteso.rainyDays());
        assertEquals(4, atteso.dryDays());

        String out = esegui("12\ns1\n2026-11-05\n0\n", DB_SPENTO, meteoDaFile(new AtomicInteger()));

        assertTrue(out.contains("Monza Centro (Monza), novembre 2026"), out);
        assertTrue(out.contains(String.format(Locale.ITALY, "%,10.2f €", atteso.avgRainyRevenue())), out);
        assertTrue(out.contains(String.format(Locale.ITALY, "%,10.2f €", atteso.avgDryRevenue())), out);
        assertTrue(out.contains(String.format(Locale.ITALY, "Differenza nei giorni di pioggia: %+.2f %%", atteso.differencePct())), out);
        assertTrue(out.contains("23 giorni senza dato meteo"), out);          // 30 giorni meno i 7 con dati
        assertTrue(out.contains("correlazione, non una causa"), out);
        assertTrue(out.contains("Open-Meteo.com (licenza CC BY 4.0)"), out);  // l'attribuzione richiesta dalla licenza
    }

    @Test
    void unknownStoreIsReportedWithoutCallingTheService() {
        AtomicInteger chiamate = new AtomicInteger();
        String out = esegui("12\nS9\n0\n", DB_SPENTO, meteoDaFile(chiamate));
        assertTrue(out.contains("Negozio sconosciuto: S9"), out);
        assertEquals(0, chiamate.get());
    }

    @Test
    void futureMonthDoesNotCallTheService() {
        AtomicInteger chiamate = new AtomicInteger();
        String out = esegui("12\nS1\n2026-12-05\n0\n", DB_SPENTO, meteoDaFile(chiamate));
        assertTrue(out.contains("Il mese di dicembre 2026 non è ancora iniziato"), out);
        assertEquals(0, chiamate.get());
    }

    @Test
    void weatherServiceFailureDoesNotEndTheMenu() {
        String out = esegui("12\nS1\n2026-11-05\n1\n0\n", DB_SPENTO, meteoGuasto());
        assertTrue(out.contains("Servizio meteo non disponibile: HTTP 503"), out);
        assertTrue(out.indexOf("Listino") > out.indexOf("Servizio meteo non disponibile"), out);   // dopo l'errore la voce 1 funziona
        assertTrue(out.contains("Arrivederci."), out);
    }

    // ----- voci 13, 14, 15 con il database spento -----

    @Test
    void switchingToDatabaseWhenItIsDownKeepsTheCurrentSales() {
        String out = esegui("13\n2\n5\n\n\n0\n", DB_SPENTO, meteoGuasto());
        assertTrue(out.contains("Errore: impossibile leggere le vendite dal database jdbc:postgresql://127.0.0.1:1/retail"), out);
        assertTrue(out.contains("Catena"), out);                              // la voce 5 ha ancora i dati del CSV
    }

    @Test
    void importWhenDatabaseIsDownReportsTheFailure() {
        String out = esegui("14\ns\n0\n", DB_SPENTO, meteoGuasto());
        assertTrue(out.contains("5.019 vendite valide"), out);
        assertTrue(out.contains("Errore: import nel database"), out);
        assertTrue(out.contains("Arrivederci."), out);
    }

    @Test
    void sqlAnalysisWhenDatabaseIsDownReportsTheFailure() {
        String out = esegui("15\n4\n0\n", DB_SPENTO, meteoGuasto());
        assertTrue(out.contains("Errore: query month_over_month non riuscita"), out);
        assertTrue(out.contains("Arrivederci."), out);
    }

    @Test
    void switchingBackToCsvReloadsTheFile() {
        String out = esegui("13\n1\n0\n", DB_SPENTO, meteoGuasto());
        assertEquals(2, out.split("5\\.019 vendite caricate", -1).length - 1, out);   // all'avvio e dopo la scelta
    }
}
