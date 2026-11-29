package io.github.auticad.retail.repository;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.db.JdbcSalesWriter;
import io.github.auticad.retail.db.PostgresIT;
import io.github.auticad.retail.exception.DatabaseException;
import io.github.auticad.retail.service.CategoryKpi;
import io.github.auticad.retail.service.MonthOverMonth;
import io.github.auticad.retail.service.MonthlyRevenue;
import io.github.auticad.retail.service.ProductRank;
import io.github.auticad.retail.source.CsvSalesSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Le query su dati veri: schema v2 (migrazione V2) più le 5.019 vendite del dataset.
 * I valori attesi sono quelli della guida, ricontrollati a mano con psql.
 */
class JdbcAnalyticsRepositoryIT extends PostgresIT {

    private static final LocalDate SEP_1 = LocalDate.of(2026, 9, 1);
    private static final LocalDate NOV_1 = LocalDate.of(2026, 11, 1);
    private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);

    private static Db db;
    private static JdbcAnalyticsRepository repo;

    @BeforeAll
    static void prepare() throws Exception {
        db = newDatabase();
        applyFile(db, "db/migrations/V2__categories.sql");
        new JdbcSalesWriter(db).insertAll(new CsvSalesSource(Path.of("data", "sales.csv")).load(), false);
        repo = new JdbcAnalyticsRepository(db);
    }

    private static BigDecimal eur(String value) {
        return new BigDecimal(value);
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, eur(expected).compareTo(actual), "atteso " + expected + " ma è " + actual);
    }

    // ----- fatturato per negozio e mese -----

    @Test
    void revenueByStoreAndMonthHasFifteenRowsAndTheRightTotal() throws Exception {
        List<MonthlyRevenue> rows = repo.revenueByStoreAndMonth();
        assertEquals(15, rows.size());                                    // 5 negozi x 3 mesi
        assertMoney("866593.63", rows.stream().map(MonthlyRevenue::revenue).reduce(BigDecimal.ZERO, BigDecimal::add));

        MonthlyRevenue monzaNov = rows.stream()
                .filter(r -> r.storeId().equals("S1") && r.month().equals(NOV_1)).findFirst().orElseThrow();
        assertEquals("Monza", monzaNov.city());
        assertMoney("78659.48", monzaNov.revenue());
    }

    // ----- classifica prodotti -----

    @Test
    void topProductsByMarginInNovember() throws Exception {
        List<ProductRank> top = repo.topProductsByMargin(NOV_1, NOV_30, 5);
        assertEquals(List.of("GI-06", "MA-05", "BO-13", "JE-02", "PA-11"),
                top.stream().map(ProductRank::sku).toList());
        assertMoney("32191.19", top.get(0).value());
        assertEquals("Giacca imbottita", top.get(0).name());
    }

    @Test
    void limitIsRespectedAndOrderIsStable() throws Exception {
        assertEquals(1, repo.topProductsByMargin(SEP_1, NOV_30, 1).size());
        assertEquals(repo.topProductsByMargin(SEP_1, NOV_30, 12), repo.topProductsByMargin(SEP_1, NOV_30, 12));
        assertEquals(12, repo.topProductsByMargin(SEP_1, NOV_30, 100).size());
    }

    @Test
    void periodWithoutSalesGivesEmptyList() throws Exception {
        assertTrue(repo.topProductsByMargin(LocalDate.of(2020, 1, 1), LocalDate.of(2020, 1, 31), 5).isEmpty());
        assertTrue(repo.marginByCategory(LocalDate.of(2020, 1, 1), LocalDate.of(2020, 1, 31)).isEmpty());
    }

    // ----- categorie -----

    @Test
    void marginByCategoryOverTheWholePeriod() throws Exception {
        List<CategoryKpi> kpis = repo.marginByCategory(SEP_1, NOV_30);
        assertEquals(List.of("accessori", "basic", "camiceria", "pantaloni", "maglieria", "capispalla", "denim"),
                kpis.stream().map(CategoryKpi::category).toList());       // dal margine percentuale più alto al più basso

        Map<String, CategoryKpi> byName = kpis.stream().collect(Collectors.toMap(CategoryKpi::category, Function.identity()));
        assertMoney("62.04", byName.get("accessori").marginPct());
        assertMoney("299665.52", byName.get("capispalla").revenue());     // più ricavi, ma margine tra i più bassi
        assertMoney("52.98", byName.get("capispalla").marginPct());
        assertEquals(3, byName.get("accessori").skus());
        assertMoney("866593.63", kpis.stream().map(CategoryKpi::revenue).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    // ----- variazione mensile -----

    @Test
    void monthOverMonthLeavesTheFirstMonthWithoutChange() throws Exception {
        List<MonthOverMonth> rows = repo.monthOverMonth();
        assertEquals(15, rows.size());
        List<MonthOverMonth> september = rows.stream().filter(r -> r.month().equals(SEP_1)).toList();
        assertEquals(5, september.size());
        assertTrue(september.stream().noneMatch(MonthOverMonth::hasChange));   // NULL, non zero
        assertTrue(september.stream().allMatch(r -> r.changePct() == null));
    }

    @Test
    void monthOverMonthChangeAndRank() throws Exception {
        List<MonthOverMonth> rows = repo.monthOverMonth();
        MonthOverMonth monzaOct = rows.stream()
                .filter(r -> r.storeId().equals("S1") && r.month().equals(LocalDate.of(2026, 10, 1))).findFirst().orElseThrow();
        assertMoney("12.90", monzaOct.changePct());
        assertEquals(1, monzaOct.rank());

        MonthOverMonth monzaNov = rows.stream()
                .filter(r -> r.storeId().equals("S1") && r.month().equals(NOV_1)).findFirst().orElseThrow();
        assertMoney("-10.56", monzaNov.changePct());
        assertEquals(1, monzaNov.rank());

        MonthOverMonth arcoreOct = rows.stream()
                .filter(r -> r.storeId().equals("S5") && r.month().equals(LocalDate.of(2026, 10, 1))).findFirst().orElseThrow();
        assertMoney("-4.69", arcoreOct.changePct());
        assertEquals(5, arcoreOct.rank());
    }

    @Test
    void ranksInEachMonthAreOneToFive() throws Exception {
        Map<LocalDate, List<Integer>> ranks = repo.monthOverMonth().stream().collect(
                Collectors.groupingBy(MonthOverMonth::month, Collectors.mapping(MonthOverMonth::rank, Collectors.toList())));
        assertEquals(3, ranks.size());
        ranks.values().forEach(r -> assertEquals(List.of(1, 2, 3, 4, 5), r.stream().sorted().toList()));
    }

    // ----- argomenti non validi e schema non migrato -----

    @Test
    void invalidArgumentsAreRejectedBeforeTouchingTheDatabase() {
        assertThrows(IllegalArgumentException.class, () -> repo.topProductsByMargin(NOV_1, NOV_30, 0));
        assertThrows(IllegalArgumentException.class, () -> repo.topProductsByMargin(NOV_30, NOV_1, 5));
        assertThrows(IllegalArgumentException.class, () -> repo.marginByCategory(NOV_30, NOV_1));
        assertThrows(NullPointerException.class, () -> repo.marginByCategory(null, NOV_1));
    }

    @Test
    void schemaV1WithoutTheViewGivesAHelpfulError() throws Exception {
        Db v1 = newDatabase();                                            // copia nuova, migrazione non applicata
        DatabaseException e = assertThrows(DatabaseException.class,
                () -> new JdbcAnalyticsRepository(v1).revenueByStoreAndMonth());
        assertTrue(e.isUndefinedTable());
        assertTrue(e.getMessage().contains("V2__categories.sql"), e.getMessage());
    }
}
