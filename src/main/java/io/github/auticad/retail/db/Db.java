package io.github.auticad.retail.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Properties;
import java.util.function.Function;

/**
 * Punto unico da cui il programma ottiene connessioni a PostgreSQL.
 * Configurazione da variabili d'ambiente con valori di sviluppo locale (gli stessi di .env.example e docker-compose.yml):
 * una password vera non finisce mai nel codice né nel repository.
 *
 * Ogni chiamata a {@link #connect()} apre una connessione nuova, che chi la riceve chiude con try-with-resources.
 * Per un'applicazione da console basta; con Spring Boot (guida G) arriverà un pool configurato in automatico.
 */
public final class Db {

    public static final String DEFAULT_URL = "jdbc:postgresql://localhost:5432/retail";
    public static final String DEFAULT_USER = "retail";
    public static final String DEFAULT_PASSWORD = "retail_dev";

    /** Secondi di attesa per aprire la connessione: senza, un database spento bloccherebbe il menu per molto. */
    private static final String CONNECT_TIMEOUT_SECONDS = "5";

    private static final String BATCH_MARKER = " was aborted: ";

    private final String url;
    private final String user;
    private final String password;

    public Db(String url, String user, String password) {
        this.url = Objects.requireNonNull(url, "url obbligatorio");
        this.user = Objects.requireNonNull(user, "utente obbligatorio");
        this.password = Objects.requireNonNull(password, "password obbligatoria");
    }

    /** Legge DB_URL, DB_USER e DB_PASSWORD dall'ambiente; una variabile assente o vuota usa il valore predefinito. */
    public static Db fromEnv() {
        return fromEnv(System::getenv);
    }

    /** Variante con l'ambiente passato dall'esterno, per provare la logica senza toccare quello vero. */
    public static Db fromEnv(Function<String, String> env) {
        return new Db(
                valueOrDefault(env.apply("DB_URL"), DEFAULT_URL),
                valueOrDefault(env.apply("DB_USER"), DEFAULT_USER),
                valueOrDefault(env.apply("DB_PASSWORD"), DEFAULT_PASSWORD));
    }

    private static String valueOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    /** Lo stesso database con un altro utente: l'agente legge con un utente di sola lettura, il resto con il proprietario. */
    public Db withCredentials(String otherUser, String otherPassword) {
        return new Db(url, otherUser, otherPassword);
    }

    public Connection connect() throws SQLException {
        Properties props = new Properties();
        props.setProperty("user", user);
        props.setProperty("password", password);
        props.setProperty("connectTimeout", CONNECT_TIMEOUT_SECONDS);
        props.setProperty("reWriteBatchedInserts", "true");   // gli INSERT in batch diventano multi-riga: molto più veloci
        return DriverManager.getConnection(url, props);
    }

    /**
     * Causa di un errore SQL in una riga sola. Il driver aggiunge dettagli su righe successive
     * (posizione nel testo della query, suggerimenti) e, per i batch, ripete tutto l'INSERT:
     * utile in un log, rumoroso in un messaggio per l'utente.
     */
    public static String shortMessage(SQLException e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return e.getClass().getSimpleName();
        }
        int newline = message.indexOf('\n');
        String first = (newline < 0 ? message : message.substring(0, newline)).strip();
        // un errore di batch ripete l'intero INSERT con i valori prima della causa vera: si tiene solo la causa
        int cause = first.indexOf(BATCH_MARKER);
        return cause < 0 ? first : first.substring(cause + BATCH_MARKER.length());
    }

    /**
     * URL senza la parte dopo il punto interrogativo, che potrebbe contenere {@code password=...}.
     * È l'unica forma che si può stampare o scrivere in un log.
     */
    public String describe() {
        int q = url.indexOf('?');
        return q < 0 ? url : url.substring(0, q);
    }

    @Override
    public String toString() {
        return "Db[" + describe() + ", utente " + user + "]";      // mai la password
    }
}
