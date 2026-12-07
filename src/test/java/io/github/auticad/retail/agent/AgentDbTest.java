package io.github.auticad.retail.agent;

import io.github.auticad.retail.db.Db;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AgentDbTest {

    @Test
    void usesTheReadOnlyUserByDefaultAndTheSameUrl() {
        Db db = AgentDb.readOnlyFromEnv(Map.of("DB_URL", "jdbc:postgresql://host:1/x", "DB_USER", "retail", "DB_PASSWORD", "segreta")::get);
        assertEquals(Db.fromEnv(Map.of("DB_URL", "jdbc:postgresql://host:1/x", "DB_USER", "agent_ro", "DB_PASSWORD", "agent_ro_dev")::get).toString(),
                db.toString());
        assertFalse(db.toString().contains("segreta"));
    }

    @Test
    void agentVariablesOverrideTheDefaults() {
        Db a = AgentDb.readOnlyFromEnv(Map.of("AGENT_DB_USER", "altro", "AGENT_DB_PASSWORD", "pwd")::get);
        Db b = AgentDb.readOnlyFromEnv(Map.of("AGENT_DB_USER", "altro", "AGENT_DB_PASSWORD", "pwd")::get);
        assertEquals(a.toString(), b.toString());
        assertTrue(a.toString().contains("altro"), a.toString());
    }
}
