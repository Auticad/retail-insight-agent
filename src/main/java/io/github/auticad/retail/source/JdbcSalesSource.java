package io.github.auticad.retail.source;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.exception.DataImportException;
import io.github.auticad.retail.model.Sale;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Vendite lette dalla tabella {@code sales} di PostgreSQL, nello stesso ordine di inserimento.
 * Per il resto del programma è una sorgente come le altre: il menu la scambia con il CSV
 * senza che SalesAnalytics sappia da dove arrivano i dati.
 */
public class JdbcSalesSource implements SalesSource {

    // nessun valore esterno entra nella query: niente parametri, niente rischio di SQL injection
    private static final String SQL =
            "SELECT store_id, sku, sale_date, quantity, unit_price FROM sales ORDER BY sale_id";

    private final Db db;

    public JdbcSalesSource(Db db) {
        this.db = Objects.requireNonNull(db, "database obbligatorio");
    }

    @Override
    public List<Sale> load() throws DataImportException {
        List<Sale> sales = new ArrayList<>();
        // try-with-resources: ResultSet, PreparedStatement e Connection si chiudono in ordine inverso, anche con errori
        try (Connection conn = db.connect();
             PreparedStatement ps = conn.prepareStatement(SQL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                sales.add(new Sale(
                        rs.getString("store_id"),
                        rs.getString("sku"),
                        rs.getObject("sale_date", LocalDate.class),      // DATE → LocalDate, senza passare da java.sql.Date
                        rs.getInt("quantity"),
                        rs.getBigDecimal("unit_price")));                // NUMERIC → BigDecimal: nessun errore di arrotondamento
            }
        } catch (SQLException e) {
            throw new DataImportException("impossibile leggere le vendite dal database " + db.describe()
                    + ": " + Db.shortMessage(e), e);
        }
        return List.copyOf(sales);
    }

    @Override
    public String description() {
        return "database " + db.describe();
    }
}
