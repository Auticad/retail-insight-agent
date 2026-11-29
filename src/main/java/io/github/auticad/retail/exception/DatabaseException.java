package io.github.auticad.retail.exception;

import java.sql.SQLException;

/**
 * Un'operazione sul database è fallita (connessione rifiutata, tabella mancante, vincolo violato).
 * Checked, come {@link DataImportException}: dipende dal mondo esterno e chi chiama deve decidere cosa fare.
 * Nasconde SQLException al resto del programma, che così non dipende da java.sql;
 * lo stato SQL (per esempio 42P01 = tabella o vista inesistente) resta disponibile per chi vuole distinguere i casi.
 */
public class DatabaseException extends Exception {

    private static final long serialVersionUID = 1L;

    /** Tabella o vista inesistente: tipico di uno schema non ancora migrato. */
    public static final String UNDEFINED_TABLE = "42P01";

    private final String sqlState;

    public DatabaseException(String message, SQLException cause) {
        super(message, cause);
        this.sqlState = cause == null ? null : cause.getSQLState();
    }

    /** Codice SQLSTATE a cinque caratteri del problema, o null se non c'era una SQLException. */
    public String getSqlState() {
        return sqlState;
    }

    public boolean isUndefinedTable() {
        return UNDEFINED_TABLE.equals(sqlState);
    }
}
