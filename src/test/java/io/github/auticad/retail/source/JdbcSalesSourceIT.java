package io.github.auticad.retail.source;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.db.JdbcSalesWriter;
import io.github.auticad.retail.db.PostgresIT;
import io.github.auticad.retail.model.Sale;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Il dataset reale del progetto: 5.019 vendite, 866.593,63 € di fatturato (i numeri della guida). */
class JdbcSalesSourceIT extends PostgresIT {

    private static final Path CSV = Path.of("data", "sales.csv");
    private static Db db;
    private static List<Sale> fromCsv;

    @BeforeAll
    static void loadCsvIntoDatabase() throws Exception {
        db = newDatabase();
        fromCsv = new CsvSalesSource(CSV).load();
        new JdbcSalesWriter(db).insertAll(fromCsv, false);
    }

    @Test
    void databaseAndCsvGiveTheSameSales() throws Exception {
        List<Sale> fromDb = new JdbcSalesSource(db).load();
        assertEquals(5019, fromDb.size());
        assertEquals(fromCsv, fromDb);               // record uguali: stesso negozio, SKU, data, quantità e prezzo
    }

    @Test
    void totalRevenueMatchesTheGuide() throws Exception {
        BigDecimal total = new JdbcSalesSource(db).load().stream()
                .map(Sale::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, new BigDecimal("866593.63").compareTo(total));
    }

    @Test
    void descriptionDoesNotLeakCredentials() throws SQLException {
        String description = new JdbcSalesSource(db).description();
        assertTrue(description.startsWith("database jdbc:postgresql://"));
        assertFalse(description.contains("retail_test"));
    }
}
