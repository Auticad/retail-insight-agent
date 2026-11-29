package io.github.auticad.retail.db;

import io.github.auticad.retail.exception.DataImportException;
import io.github.auticad.retail.exception.DatabaseException;
import io.github.auticad.retail.model.Sale;
import io.github.auticad.retail.source.JdbcSalesSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JdbcSalesWriterIT extends PostgresIT {

    private static Db db;
    private final JdbcSalesWriter writer = new JdbcSalesWriter(db);

    @BeforeAll
    static void createDatabase() throws SQLException {
        db = newDatabase();
    }

    @BeforeEach
    void emptyTable() throws SQLException {
        execute(db, "TRUNCATE sales RESTART IDENTITY");
    }

    private static Sale sale(String store, String sku, String date, int qty, String price) {
        return new Sale(store, sku, LocalDate.parse(date), qty, new BigDecimal(price));
    }

    private static List<Sale> threeSales() {
        return List.of(
                sale("S1", "FE-01", "2026-11-03", 2, "39.90"),
                sale("S2", "JE-02", "2026-11-03", 1, "59.00"),
                sale("S1", "TS-03", "2026-11-04", 5, "14.90"));
    }

    @Test
    void writtenSalesAreReadBackIdentical() throws Exception {
        assertEquals(3, writer.insertAll(threeSales(), false));
        assertEquals(threeSales(), new JdbcSalesSource(db).load());     // stessi valori, stesso ordine, stessi decimali
    }

    @Test
    void insertWithoutReplaceAppendsToExistingRows() throws Exception {
        writer.insertAll(threeSales(), false);
        writer.insertAll(threeSales(), false);
        assertEquals(6, count(db, "sales"));
    }

    @Test
    void replaceExistingEmptiesTheTableFirst() throws Exception {
        writer.insertAll(threeSales(), false);
        writer.insertAll(List.of(sale("S5", "SC-07", "2026-11-10", 1, "24.90")), true);
        List<Sale> now = new JdbcSalesSource(db).load();
        assertEquals(1, now.size());
        assertEquals("S5", now.get(0).storeId());
    }

    @Test
    void replaceExistingRestartsNumbering() throws Exception {
        writer.insertAll(threeSales(), false);
        writer.insertAll(threeSales(), true);
        try (var conn = db.connect(); var st = conn.createStatement();
             var rs = st.executeQuery("SELECT MIN(sale_id) FROM sales")) {
            rs.next();
            assertEquals(1, rs.getLong(1));
        }
    }

    @Test
    void failureRollsBackEverythingIncludingTheTruncate() throws Exception {
        writer.insertAll(threeSales(), false);
        List<Sale> bad = new ArrayList<>(threeSales());
        bad.add(sale("S1", "XX-99", "2026-11-05", 1, "10.00"));         // SKU che non esiste: viola la chiave esterna

        DatabaseException e = assertThrows(DatabaseException.class, () -> writer.insertAll(bad, true));

        assertEquals("23503", e.getSqlState());                          // foreign_key_violation
        assertEquals(threeSales(), new JdbcSalesSource(db).load());      // le tre righe di prima sono ancora tutte lì
    }

    @Test
    void failureInTheMiddleOfAnInsertLeavesNoPartialRows() throws Exception {
        // la classe Sale accetta questo prezzo, la colonna NUMERIC(10,2) no: solo il database può accorgersene
        List<Sale> bad = List.of(
                sale("S1", "FE-01", "2026-11-03", 2, "39.90"),
                sale("S1", "FE-01", "2026-11-03", 1, "99999999999.00"));
        DatabaseException e = assertThrows(DatabaseException.class, () -> writer.insertAll(bad, false));
        assertEquals("22003", e.getSqlState());                          // numeric_value_out_of_range
        assertEquals(0, count(db, "sales"));                             // nemmeno la prima riga, che era valida
    }

    @Test
    void batchesLargerThanTheBatchSizeAreFullyInserted() throws Exception {
        List<Sale> many = new ArrayList<>();
        for (int i = 0; i < 2 * JdbcSalesWriter.BATCH_SIZE + 500; i++) {
            many.add(sale("S1", "FE-01", "2026-11-03", 1, "39.90"));
        }
        assertEquals(2500, writer.insertAll(many, false));
        assertEquals(2500, count(db, "sales"));
    }

    @Test
    void emptyListWithoutReplaceIsANoOp() throws Exception {
        writer.insertAll(threeSales(), false);
        assertEquals(0, writer.insertAll(List.of(), false));
        assertEquals(3, count(db, "sales"));
    }

    @Test
    void emptyListWithReplaceIsRefusedAndTableIsUntouched() throws Exception {
        writer.insertAll(threeSales(), false);
        assertThrows(IllegalArgumentException.class, () -> writer.insertAll(List.of(), true));
        assertEquals(3, count(db, "sales"));
    }

    @Test
    void sourceOnEmptyTableReturnsEmptyList() throws DataImportException {
        assertTrue(new JdbcSalesSource(db).load().isEmpty());
    }
}
