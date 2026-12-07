package io.github.auticad.retail.db;

import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import org.junit.jupiter.api.BeforeAll;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Base dei test di integrazione: un PostgreSQL 16 vero, usa e getta, avviato da Testcontainers.
 *
 * L'immagine è pgvector/pgvector:pg16 (PostgreSQL 16 con l'estensione pgvector): serve ai test del RAG e per il resto si comporta come postgres:16.
 *
 * Un solo container per tutta l'esecuzione (si avvia in qualche secondo, ripeterlo per ogni classe costerebbe minuti).
 * L'isolamento tra le classi non lo dà il container ma il database: ogni classe lavora su una copia nuova,
 * ottenuta con {@code CREATE DATABASE ... TEMPLATE}, che parte da schema v1 e anagrafiche già caricati
 * dagli script di {@code db/init} (stessi file di docker-compose.yml, senza la parte che carica le vendite).
 *
 * Se Docker non è acceso i test vengono saltati, non falliscono: {@code mvn verify} resta utilizzabile ovunque.
 * Il nome termina in IT ma la classe è astratta: Failsafe esegue solo le sottoclassi.
 */
public abstract class PostgresIT {

    private static final AtomicInteger DB_COUNTER = new AtomicInteger();
    private static PostgreSQLContainer postgres;

    @BeforeAll
    static synchronized void startContainer() {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker non disponibile: test di integrazione saltati");
        if (postgres == null) {
            postgres = new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"))
                    .withDatabaseName("retail")
                    .withUsername("retail")
                    .withPassword("retail_test")
                    .withCopyFileToContainer(MountableFile.forHostPath("db/init/01_schema.sql"),
                            "/docker-entrypoint-initdb.d/01_schema.sql")
                    .withCopyFileToContainer(MountableFile.forHostPath("db/init/02_seed.sql"),
                            "/docker-entrypoint-initdb.d/02_seed.sql");
            postgres.start();             // lo spegne Ryuk, il container di servizio di Testcontainers, a fine esecuzione
        }
    }

    /** Un database nuovo, copia di quello iniziale (schema v1 e anagrafiche, nessuna vendita). */
    protected static Db newDatabase() throws SQLException {
        String name = "it_" + DB_COUNTER.incrementAndGet();
        try (Connection admin = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             Statement st = admin.createStatement()) {
            st.execute("CREATE DATABASE " + name + " TEMPLATE " + postgres.getDatabaseName());
        }
        String url = "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/" + name;
        return new Db(url, postgres.getUsername(), postgres.getPassword());
    }

    /** Esegue uno o più comandi SQL (per esempio una migrazione letta da file) senza parametri. */
    protected static void execute(Db db, String sql) throws SQLException {
        try (Connection conn = db.connect(); Statement st = conn.createStatement()) {
            st.execute(sql);
        }
    }

    protected static void applyFile(Db db, String relativePath) throws Exception {
        execute(db, Files.readString(Path.of(relativePath)));
    }

    protected static long count(Db db, String table) throws SQLException {
        try (Connection conn = db.connect();
             Statement st = conn.createStatement();
             var rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rs.next();
            return rs.getLong(1);
        }
    }
}
