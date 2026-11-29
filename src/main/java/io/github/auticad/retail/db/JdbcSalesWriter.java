package io.github.auticad.retail.db;

import io.github.auticad.retail.exception.DatabaseException;
import io.github.auticad.retail.model.Sale;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Objects;

/**
 * Scrive le vendite nella tabella {@code sales}: un'unica transazione, inserimenti in batch.
 *
 * Tutto o niente: se una riga viola un vincolo (per esempio uno SKU sconosciuto) il rollback annulla
 * anche le righe già inviate e, se richiesto, anche lo svuotamento della tabella. Il database
 * non resta mai a metà, e un import fallito si può correggere e rilanciare senza pulizie manuali.
 */
public class JdbcSalesWriter {

    /** Ogni 1.000 righe il batch viene inviato: pochi viaggi di rete senza tenere tutto in memoria nel driver. */
    public static final int BATCH_SIZE = 1000;

    private static final String INSERT =
            "INSERT INTO sales (store_id, sku, sale_date, quantity, unit_price) VALUES (?, ?, ?, ?, ?)";

    private final Db db;

    public JdbcSalesWriter(Db db) {
        this.db = Objects.requireNonNull(db, "database obbligatorio");
    }

    /**
     * Inserisce le vendite in una sola transazione.
     *
     * @param replaceExisting se true svuota prima la tabella e riparte la numerazione (TRUNCATE ... RESTART IDENTITY);
     *                        in PostgreSQL anche il TRUNCATE è transazionale, quindi un errore lo annulla
     * @return numero di righe inserite
     * @throws DatabaseException se qualunque passo fallisce; in quel caso il database è invariato
     */
    public int insertAll(List<Sale> sales, boolean replaceExisting) throws DatabaseException {
        Objects.requireNonNull(sales, "vendite obbligatorie");
        if (replaceExisting && sales.isEmpty()) {
            // un CSV illeggibile non deve poter cancellare le vendite del database
            throw new IllegalArgumentException("nessuna vendita da importare: rifiuto di svuotare la tabella");
        }
        try (Connection conn = db.connect()) {
            conn.setAutoCommit(false);                       // da qui in poi niente è definitivo finché non c'è commit
            try {
                if (replaceExisting) {
                    try (Statement st = conn.createStatement()) {
                        st.execute("TRUNCATE sales RESTART IDENTITY");
                    }
                }
                int rows = insertBatched(conn, sales);
                conn.commit();
                return rows;
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(conn, e);
                throw e;
            }
        } catch (SQLException e) {
            throw new DatabaseException("import nel database " + db.describe() + " non riuscito, nessuna riga modificata: "
                    + Db.shortMessage(e), e);
        }
    }

    private static int insertBatched(Connection conn, List<Sale> sales) throws SQLException {
        int rows = 0;
        try (PreparedStatement ps = conn.prepareStatement(INSERT)) {
            for (Sale s : sales) {
                ps.setString(1, s.storeId());
                ps.setString(2, s.sku());
                ps.setObject(3, s.date());                   // LocalDate: il driver lo converte in DATE
                ps.setInt(4, s.quantity());
                ps.setBigDecimal(5, s.unitPrice());
                ps.addBatch();
                if (++rows % BATCH_SIZE == 0) {
                    ps.executeBatch();
                }
            }
            ps.executeBatch();                               // l'ultimo blocco, anche se più corto di BATCH_SIZE
        }
        return rows;
    }

    /** Il rollback non deve nascondere l'errore che l'ha reso necessario: se fallisce, si allega come suppressed. */
    private static void rollbackQuietly(Connection conn, Exception cause) {
        try {
            conn.rollback();
        } catch (SQLException rollbackFailure) {
            cause.addSuppressed(rollbackFailure);
        }
    }
}
