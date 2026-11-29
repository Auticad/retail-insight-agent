package io.github.auticad.retail.repository;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.exception.DatabaseException;
import io.github.auticad.retail.service.CategoryKpi;
import io.github.auticad.retail.service.MonthOverMonth;
import io.github.auticad.retail.service.MonthlyRevenue;
import io.github.auticad.retail.service.ProductRank;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Analisi calcolate dal database: un metodo per ogni query di {@code db/queries}.
 *
 * Il calcolo avviene dove stanno i dati: il database restituisce poche righe già aggregate invece
 * di milioni di vendite da sommare in Java. I nomi dei metodi coincidono con quelli di
 * {@code SalesAnalytics} e saranno gli strumenti che la guida F offrirà all'agente.
 * Le query richiedono lo schema v2 (vista {@code v_sales_enriched}).
 *
 * Tutti i valori esterni (date, limite) viaggiano come parametri di un PreparedStatement:
 * nessuno entra nel testo SQL, e un modello linguistico che li sceglie non può iniettare comandi.
 */
public class JdbcAnalyticsRepository {

    private final Db db;

    public JdbcAnalyticsRepository(Db db) {
        this.db = Objects.requireNonNull(db, "database obbligatorio");
    }

    /** Fatturato di ogni negozio in ogni mese, per negozio e mese. */
    public List<MonthlyRevenue> revenueByStoreAndMonth() throws DatabaseException {
        return query("revenue_by_store_month", ps -> { }, rs -> new MonthlyRevenue(
                rs.getString("store_id"),
                rs.getString("city"),
                rs.getObject("month", LocalDate.class),
                rs.getBigDecimal("revenue")));
    }

    /** I primi limit prodotti per margine nel periodo (estremi inclusi); a parità decide lo SKU. */
    public List<ProductRank> topProductsByMargin(LocalDate from, LocalDate to, int limit) throws DatabaseException {
        requirePeriod(from, to);
        if (limit < 1) {
            throw new IllegalArgumentException("limit deve essere almeno 1: " + limit);
        }
        return query("top_products_by_margin", ps -> {
            ps.setObject(1, from);
            ps.setObject(2, to);
            ps.setInt(3, limit);
        }, rs -> new ProductRank(rs.getString("sku"), rs.getString("name"), rs.getBigDecimal("margin")));
    }

    /** Fatturato, margine e margine percentuale per categoria nel periodo; dal margine percentuale più alto. */
    public List<CategoryKpi> marginByCategory(LocalDate from, LocalDate to) throws DatabaseException {
        requirePeriod(from, to);
        return query("margin_by_category", ps -> {
            ps.setObject(1, from);
            ps.setObject(2, to);
        }, rs -> new CategoryKpi(
                rs.getString("category"),
                rs.getBigDecimal("revenue"),
                rs.getBigDecimal("margin"),
                rs.getBigDecimal("margin_pct"),
                rs.getLong("skus")));
    }

    /** Variazione mensile e classifica dei negozi, per mese e posizione. */
    public List<MonthOverMonth> monthOverMonth() throws DatabaseException {
        return query("month_over_month", ps -> { }, rs -> new MonthOverMonth(
                rs.getString("store_id"),
                rs.getObject("month", LocalDate.class),
                rs.getBigDecimal("revenue"),
                rs.getBigDecimal("change_pct"),              // NULL nel primo mese: getBigDecimal restituisce null, non zero
                rs.getInt("rank_in_month")));
    }

    // ----- supporto -----

    @FunctionalInterface
    private interface ParameterSetter {
        void set(PreparedStatement ps) throws SQLException;
    }

    @FunctionalInterface
    private interface RowMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    private <T> List<T> query(String queryName, ParameterSetter setter, RowMapper<T> mapper) throws DatabaseException {
        String sql = readQuery(queryName);
        try (Connection conn = db.connect();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            setter.set(ps);
            List<T> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(mapper.map(rs));
                }
            }
            return List.copyOf(out);
        } catch (SQLException e) {
            String hint = DatabaseException.UNDEFINED_TABLE.equals(e.getSQLState())
                    ? " (lo schema v2 è applicato? vedi db/migrations/V2__categories.sql)" : "";
            throw new DatabaseException("query " + queryName + " non riuscita: " + Db.shortMessage(e) + hint, e);
        }
    }

    /** Il testo SQL sta nel file db/queries/{nome}.sql, copiato nel classpath dal pom: un'unica fonte per Java e per psql. */
    static String readQuery(String queryName) {
        String path = "/db/queries/" + queryName + ".sql";
        try (InputStream in = JdbcAnalyticsRepository.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("query non trovata nel classpath: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("lettura di " + path + " non riuscita", e);
        }
    }

    private static void requirePeriod(LocalDate from, LocalDate to) {
        Objects.requireNonNull(from, "data iniziale obbligatoria");
        Objects.requireNonNull(to, "data finale obbligatoria");
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("la data finale " + to + " precede quella iniziale " + from);
        }
    }
}
