package io.github.auticad.retail.agent;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.exception.DatabaseException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Memoria a lungo termine: fatti e preferenze che devono sopravvivere alla sessione, su una tabella per utente.
 *
 * È un trattamento di dati personali, quindi ha tre limiti scritti nel codice: una durata (expires_at), un filtro che
 * rifiuta email e numeri lunghi, una cancellazione ({@link #forget}). Lo user_id non lo decide mai il modello:
 * lo fissa il codice quando crea gli strumenti ({@link #toolsFor}).
 */
public final class JdbcMemoryStore {

    static final int DEFAULT_DAYS = 180;
    private static final int MAX_FACTS = 20;
    private static final Pattern FORBIDDEN = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+|\\d{9,}");

    private final Db db;

    public JdbcMemoryStore(Db db) {
        this.db = db;
    }

    public void remember(String userId, String key, String value, int days) throws DatabaseException {
        if (key == null || key.isBlank() || value == null || value.isBlank()) {
            throw new IllegalArgumentException("servono sia key sia value");
        }
        if (FORBIDDEN.matcher(value).find() || FORBIDDEN.matcher(key).find()) {
            throw new IllegalArgumentException("non salvo email o numeri identificativi nella memoria");
        }
        if (days < 1) {
            throw new IllegalArgumentException("la durata deve essere almeno 1 giorno: " + days);
        }
        // upsert: se la chiave esiste già si aggiorna il valore invece di fallire
        String sql = """
                INSERT INTO agent_memory (user_id, mem_key, mem_value, updated_at, expires_at)
                VALUES (?, ?, ?, now(), ?)
                ON CONFLICT (user_id, mem_key)
                DO UPDATE SET mem_value = EXCLUDED.mem_value, updated_at = now(), expires_at = EXCLUDED.expires_at
                """;
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.setString(2, key.strip().toLowerCase());
            ps.setString(3, value.strip());
            ps.setTimestamp(4, Timestamp.valueOf(LocalDateTime.now().plusDays(days)));
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException("salvataggio in memoria non riuscito: " + Db.shortMessage(e) + hint(e), e);
        }
    }

    public Map<String, String> recall(String userId) throws DatabaseException {
        String sql = """
                SELECT mem_key, mem_value FROM agent_memory
                WHERE user_id = ? AND (expires_at IS NULL OR expires_at > now())
                ORDER BY updated_at DESC, mem_key LIMIT ?
                """;
        Map<String, String> out = new LinkedHashMap<>();
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.setInt(2, MAX_FACTS);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.put(rs.getString(1), rs.getString(2));
                }
            }
        } catch (SQLException e) {
            throw new DatabaseException("lettura della memoria non riuscita: " + Db.shortMessage(e) + hint(e), e);
        }
        return out;
    }

    /** Cancella tutto ciò che si sa di un utente (diritto alla cancellazione). Restituisce quanti fatti ha eliminato. */
    public int forget(String userId) throws DatabaseException {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement("DELETE FROM agent_memory WHERE user_id = ?")) {
            ps.setString(1, userId);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException("cancellazione della memoria non riuscita: " + Db.shortMessage(e) + hint(e), e);
        }
    }

    private static String hint(SQLException e) {
        return DatabaseException.UNDEFINED_TABLE.equals(e.getSQLState())
                ? " (la tabella manca: applica db/migrations/V4__agent_memory.sql)" : "";
    }

    /** Gli stessi metodi offerti all'agente come strumenti, legati a un utente deciso dal codice. */
    public List<Tool> toolsFor(String userId) {
        return List.of(
                Tool.of("remember",
                        "Salva una preferenza o un fatto stabile dell'utente (per esempio il formato dei report preferito). "
                                + "Non salvare dati personali, email o numeri di telefono.",
                        JsonSchema.object()
                                .string("key", "Nome breve del fatto, per esempio formato_report", true)
                                .string("value", "Valore da ricordare", true).build(),
                        args -> {
                            remember(userId, args.path("key").asText(""), args.path("value").asText(""), DEFAULT_DAYS);
                            return Map.of("stato", "salvato");
                        }),
                Tool.of("recall",
                        "Restituisce le preferenze e i fatti salvati per l'utente corrente. Chiamalo all'inizio di ogni conversazione.",
                        JsonSchema.object().build(),
                        args -> recall(userId)));
    }
}
