package io.github.auticad.retail.db;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DbTest {

    @Test
    void usesLocalDefaultsWhenEnvironmentIsEmpty() {
        Db db = Db.fromEnv(Map.<String, String>of()::get);
        assertEquals(Db.DEFAULT_URL, db.describe());
    }

    @Test
    void blankValuesFallBackToDefaults() {
        Db db = Db.fromEnv(name -> "   ");
        assertEquals(Db.DEFAULT_URL, db.describe());
    }

    @Test
    void environmentOverridesDefaults() {
        Map<String, String> env = Map.of("DB_URL", "jdbc:postgresql://db.example:6543/altro", "DB_USER", "u", "DB_PASSWORD", "p");
        assertEquals("jdbc:postgresql://db.example:6543/altro", Db.fromEnv(env::get).describe());
    }

    @Test
    void describeAndToStringNeverExposeSecrets() {
        Db db = new Db("jdbc:postgresql://h:5432/retail?user=x&password=segretissima", "mario", "pw-segreta");
        assertEquals("jdbc:postgresql://h:5432/retail", db.describe());
        assertFalse(db.toString().contains("segretissima"));
        assertFalse(db.toString().contains("pw-segreta"));
        assertTrue(db.toString().contains("mario"));
    }

    @Test
    void rejectsNulls() {
        assertThrows(NullPointerException.class, () -> new Db(null, "u", "p"));
        assertThrows(NullPointerException.class, () -> new Db("jdbc:postgresql://h/d", null, "p"));
        assertThrows(NullPointerException.class, () -> new Db("jdbc:postgresql://h/d", "u", null));
    }

    @Test
    void unreachableDatabaseFailsFastWithSqlException() {
        // porta 1 sulla macchina locale: connessione rifiutata subito, nessun timeout da attendere
        Db db = new Db("jdbc:postgresql://127.0.0.1:1/retail", "u", "p");
        assertThrows(SQLException.class, db::connect);
    }

    @Test
    void shortMessageKeepsOnlyTheFirstLine() {
        SQLException e = new SQLException("ERROR: relation \"x\" does not exist\n  Position: 526");
        assertEquals("ERROR: relation \"x\" does not exist", Db.shortMessage(e));
        assertEquals("SQLException", Db.shortMessage(new SQLException((String) null)));
        assertEquals("una riga", Db.shortMessage(new SQLException("una riga")));
        SQLException batch = new SQLException("Batch entry 0 INSERT INTO sales (a) VALUES (('S1')) was aborted: ERROR: numeric field overflow  Detail: x\n  Call getNextException");
        assertEquals("ERROR: numeric field overflow  Detail: x", Db.shortMessage(batch));
    }
}
