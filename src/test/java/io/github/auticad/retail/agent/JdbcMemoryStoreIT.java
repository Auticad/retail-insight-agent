package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.db.PostgresIT;
import io.github.auticad.retail.exception.DatabaseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** La memoria a lungo termine su un PostgreSQL vero. */
class JdbcMemoryStoreIT extends PostgresIT {

    private Db db;
    private JdbcMemoryStore store;

    @BeforeEach
    void freshDatabase() throws Exception {
        db = newDatabase();
        applyFile(db, "db/migrations/V4__agent_memory.sql");
        store = new JdbcMemoryStore(db);
    }

    @Test
    void rememberAndRecallPerUser() throws Exception {
        store.remember("rossi", "Formato_Report", "  per categoria ", 30);
        store.remember("bianchi", "formato_report", "per negozio", 30);
        assertEquals(Map.of("formato_report", "per categoria"), store.recall("rossi"));
        assertEquals(Map.of("formato_report", "per negozio"), store.recall("bianchi"));
        assertTrue(store.recall("verdi").isEmpty());
    }

    @Test
    void rememberingTheSameKeyUpdatesTheValue() throws Exception {
        store.remember("rossi", "formato", "per categoria", 30);
        store.remember("rossi", "formato", "per negozio", 30);
        assertEquals(Map.of("formato", "per negozio"), store.recall("rossi"));
        assertEquals(1, count(db, "agent_memory"));
    }

    @Test
    void expiredFactsAreNotRecalled() throws Exception {
        store.remember("rossi", "vecchio", "valore", 30);
        store.remember("rossi", "nuovo", "valore", 30);
        execute(db, "UPDATE agent_memory SET expires_at = now() - interval '1 day' WHERE mem_key = 'vecchio'");
        assertEquals(List.of("nuovo"), List.copyOf(store.recall("rossi").keySet()));
    }

    @Test
    void personalDataIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> store.remember("rossi", "contatto", "mario.rossi@example.com", 30));
        assertThrows(IllegalArgumentException.class, () -> store.remember("rossi", "telefono", "3331234567", 30));
        assertThrows(IllegalArgumentException.class, () -> store.remember("rossi", "", "x", 30));
        assertThrows(IllegalArgumentException.class, () -> store.remember("rossi", "k", "v", 0));
    }

    @Test
    void forgetDeletesOnlyThatUser() throws Exception {
        store.remember("rossi", "a", "1", 30);
        store.remember("rossi", "b", "2", 30);
        store.remember("bianchi", "a", "1", 30);
        assertEquals(2, store.forget("rossi"));
        assertTrue(store.recall("rossi").isEmpty());
        assertEquals(1, store.recall("bianchi").size());
        assertEquals(0, store.forget("rossi"));
    }

    @Test
    void theUserIdIsFixedByTheCodeNotChosenByTheModel() throws Exception {
        ToolBox box = new ToolBox(store.toolsFor("rossi"));
        // un modello (o un testo ostile) prova a scrivere nella memoria di un altro utente
        ToolBox.Outcome o = box.execute("remember", "{\"key\":\"formato\",\"value\":\"per categoria\",\"user_id\":\"bianchi\"}");
        assertFalse(o.failed(), o.content());
        assertEquals(1, store.recall("rossi").size());
        assertTrue(store.recall("bianchi").isEmpty());
        String recalled = box.execute("recall", "{}").content();
        assertEquals("per categoria", new ObjectMapper().readTree(recalled).path("formato").asText());
    }

    @Test
    void theToolRefusesPersonalDataWithAMessageForTheModel() {
        ToolBox box = new ToolBox(store.toolsFor("rossi"));
        ToolBox.Outcome o = box.execute("remember", "{\"key\":\"contatto\",\"value\":\"mario@example.com\"}");
        assertTrue(o.failed());
        assertTrue(o.content().contains("non salvo email"), o.content());
    }

    @Test
    void aMissingTableExplainsWhichMigrationToApply() throws Exception {
        Db withoutTable = newDatabase();
        DatabaseException e = assertThrows(DatabaseException.class, () -> new JdbcMemoryStore(withoutTable).recall("rossi"));
        assertTrue(e.getMessage().contains("V4__agent_memory.sql"), e.getMessage());
    }

    @Test
    void theReadOnlyUserCannotTouchTheMemoryTable() throws Exception {
        applyFile(db, "db/migrations/V2__categories.sql");
        applyFile(db, "db/migrations/V3__agent_readonly.sql");
        store.remember("rossi", "a", "1", 30);
        Db agent = db.withCredentials("agent_ro", "agent_ro_dev");
        try (Connection c = agent.connect(); Statement st = c.createStatement()) {
            SQLException e = assertThrows(SQLException.class, () -> st.executeQuery("SELECT * FROM agent_memory"));
            assertEquals("42501", e.getSQLState(), "permission denied");
        }
    }
}
