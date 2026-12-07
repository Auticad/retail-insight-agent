package io.github.auticad.retail.agent;

import io.github.auticad.retail.db.Db;

import java.util.function.Function;

/**
 * La connessione che usano gli strumenti dell'agente: stesso database del programma, ma con l'utente di SOLA LETTURA
 * creato da {@code db/migrations/V3__agent_readonly.sql}. DB_URL viene dall'ambiente come per il resto del programma;
 * AGENT_DB_USER e AGENT_DB_PASSWORD (predefiniti agent_ro e agent_ro_dev) sostituiscono DB_USER e DB_PASSWORD.
 */
public final class AgentDb {

    public static final String DEFAULT_USER = "agent_ro";
    public static final String DEFAULT_PASSWORD = "agent_ro_dev";

    private AgentDb() {
    }

    public static Db readOnlyFromEnv() {
        return readOnlyFromEnv(System::getenv);
    }

    public static Db readOnlyFromEnv(Function<String, String> env) {
        return Db.fromEnv(name -> switch (name) {
            case "DB_USER" -> valueOrDefault(env.apply("AGENT_DB_USER"), DEFAULT_USER);
            case "DB_PASSWORD" -> valueOrDefault(env.apply("AGENT_DB_PASSWORD"), DEFAULT_PASSWORD);
            default -> env.apply(name);
        });
    }

    private static String valueOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
