package io.github.auticad.retail.repository;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Controlli sui file SQL che non richiedono un database: ogni query ha lo scopo scritto,
 * dichiara quanti parametri ha, e quel numero coincide con i segnaposto «?» del testo.
 * Un parametro in più o in meno verrebbe altrimenti scoperto solo a runtime.
 */
class QueryFilesTest {

    private static final Path DIR = Path.of("db", "queries");
    private static final Pattern PARAMS = Pattern.compile("(?m)^-- Parametri: (nessuno|\\d+)");

    private static List<Path> queryFiles() throws IOException {
        try (Stream<Path> files = Files.list(DIR)) {
            return files.filter(p -> p.toString().endsWith(".sql")).sorted().toList();
        }
    }

    private static String code(String sql) {
        return sql.lines().filter(l -> !l.stripLeading().startsWith("--")).reduce("", (a, b) -> a + b + "\n");
    }

    @Test
    void thereAreFourQueries() throws IOException {
        assertEquals(List.of("margin_by_category.sql", "month_over_month.sql", "revenue_by_store_month.sql",
                "top_products_by_margin.sql"), queryFiles().stream().map(p -> p.getFileName().toString()).toList());
    }

    @Test
    void everyQueryExplainsItsPurposeAndParameters() throws IOException {
        for (Path file : queryFiles()) {
            String sql = Files.readString(file);
            assertTrue(sql.startsWith("-- Scopo:"), file + ": manca lo scopo in prima riga");
            assertTrue(PARAMS.matcher(sql).find(), file + ": manca la riga «-- Parametri: ...»");
        }
    }

    @Test
    void declaredParameterCountMatchesPlaceholders() throws IOException {
        for (Path file : queryFiles()) {
            String sql = Files.readString(file);
            Matcher m = PARAMS.matcher(sql);
            assertTrue(m.find(), file.toString());
            int declared = m.group(1).equals("nessuno") ? 0 : Integer.parseInt(m.group(1));
            long placeholders = code(sql).chars().filter(c -> c == '?').count();
            assertEquals(declared, placeholders, file + ": parametri dichiarati e segnaposto non coincidono");
        }
    }

    @Test
    void queriesAreReadOnlySelects() throws IOException {
        for (Path file : queryFiles()) {
            String code = code(Files.readString(file)).strip().toUpperCase();
            assertTrue(code.startsWith("SELECT") || code.startsWith("WITH"), file + ": non è una lettura");
            for (String forbidden : List.of("INSERT ", "UPDATE ", "DELETE ", "DROP ", "TRUNCATE ", "ALTER ", "CREATE ")) {
                assertFalse(code.contains(forbidden), file + " contiene " + forbidden.strip());
            }
        }
    }

    @Test
    void everyQueryIsOneStatementEndingWithASemicolon() throws IOException {
        for (Path file : queryFiles()) {
            String code = code(Files.readString(file)).strip();
            assertTrue(code.endsWith(";"), file.toString());
            assertEquals(1, code.chars().filter(c -> c == ';').count(), file + ": più di un comando");
        }
    }

    @Test
    void queriesAreAvailableOnTheClasspathWithTheSameText() throws IOException {
        for (Path file : queryFiles()) {
            String name = file.getFileName().toString().replace(".sql", "");
            assertEquals(Files.readString(file), JdbcAnalyticsRepository.readQuery(name));
        }
    }

    @Test
    void unknownQueryNameIsAClearError() {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> JdbcAnalyticsRepository.readQuery("non_esiste"));
        assertTrue(e.getMessage().contains("non_esiste"));
    }
}
