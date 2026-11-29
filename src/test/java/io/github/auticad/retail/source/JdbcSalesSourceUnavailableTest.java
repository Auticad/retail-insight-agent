package io.github.auticad.retail.source;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.db.JdbcSalesWriter;
import io.github.auticad.retail.exception.DataImportException;
import io.github.auticad.retail.exception.DatabaseException;
import io.github.auticad.retail.model.Sale;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Il comportamento quando il database non c'è si prova senza Docker: basta una porta dove nessuno ascolta. */
class JdbcSalesSourceUnavailableTest {

    private static final Db DOWN = new Db("jdbc:postgresql://127.0.0.1:1/retail", "u", "p");

    @Test
    void sourceReportsDatabaseDownAsDataImportException() {
        DataImportException e = assertThrows(DataImportException.class, () -> new JdbcSalesSource(DOWN).load());
        assertTrue(e.getMessage().contains("127.0.0.1:1"), e.getMessage());
        assertInstanceOf(java.sql.SQLException.class, e.getCause());
    }

    @Test
    void errorMessageNeverContainsPassword() {
        Db db = new Db("jdbc:postgresql://127.0.0.1:1/retail", "mario", "pw-segreta");
        DataImportException e = assertThrows(DataImportException.class, () -> new JdbcSalesSource(db).load());
        assertFalse(e.getMessage().contains("pw-segreta"));
    }

    @Test
    void sourceDescriptionNamesTheDatabase() {
        assertEquals("database jdbc:postgresql://127.0.0.1:1/retail", new JdbcSalesSource(DOWN).description());
    }

    @Test
    void writerReportsDatabaseDownAsDatabaseException() {
        List<Sale> sales = List.of(new Sale("S1", "FE-01", LocalDate.of(2026, 11, 1), 1, new BigDecimal("39.90")));
        DatabaseException e = assertThrows(DatabaseException.class, () -> new JdbcSalesWriter(DOWN).insertAll(sales, false));
        assertFalse(e.isUndefinedTable());
    }

    @Test
    void writerRefusesToEmptyTableWithNoData() {
        assertThrows(IllegalArgumentException.class, () -> new JdbcSalesWriter(DOWN).insertAll(List.of(), true));
    }
}
