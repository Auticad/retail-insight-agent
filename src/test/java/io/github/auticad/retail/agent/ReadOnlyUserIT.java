package io.github.auticad.retail.agent;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.db.PostgresIT;
import io.github.auticad.retail.repository.JdbcAnalyticsRepository;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/** L'utente agent_ro: legge i dati di vendita, non può modificarli. L'ultima difesa se uno strumento o un prompt vanno storti. */
class ReadOnlyUserIT extends PostgresIT {

    private static Db owner;
    private static Db agent;

    @BeforeAll
    static void createDatabase() throws Exception {
        owner = newDatabase();
        applyFile(owner, "db/migrations/V2__categories.sql");
        applyFile(owner, "db/migrations/V3__agent_readonly.sql");
        agent = owner.withCredentials("agent_ro", "agent_ro_dev");
    }

    private static String sqlState(String sql) throws SQLException {
        try (Connection c = agent.connect(); Statement st = c.createStatement()) {
            try {
                st.execute(sql);
                return "ok";
            } catch (SQLException e) {
                return e.getSQLState();
            }
        }
    }

    @Test
    void canReadTheViewTheToolsUse() throws Exception {
        assertEquals("ok", sqlState("SELECT count(*) FROM v_sales_enriched"));
    }

    @Test
    void cannotReadTheTablesUnderTheView() throws Exception {
        assertEquals("42501", sqlState("SELECT * FROM stores"));
        assertEquals("42501", sqlState("SELECT * FROM sales"));
    }

    @Test
    void theAnalyticsQueriesWorkWithTheReadOnlyUser() throws Exception {
        assertTrue(new JdbcAnalyticsRepository(agent).monthOverMonth().isEmpty(), "database vuoto ma query eseguibili");
    }

    @Test
    void cannotWriteChangeOrDelete() throws Exception {
        assertEquals("42501", sqlState("INSERT INTO categories (name) VALUES ('hack')"));
        assertEquals("42501", sqlState("UPDATE stores SET city = 'x'"));
        assertEquals("42501", sqlState("DELETE FROM sales"));
        assertEquals("42501", sqlState("DROP TABLE sales"));
        assertEquals("42501", sqlState("TRUNCATE sales"));
    }

    @Test
    void migrationCanBeAppliedTwice() throws Exception {
        applyFile(owner, "db/migrations/V3__agent_readonly.sql");
        assertEquals("ok", sqlState("SELECT 1"));
    }
}
