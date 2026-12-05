package io.github.auticad.retail.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Report narrativo verificato: il codice calcola i KPI, il modello li commenta, il codice controlla i numeri.
 * Se il commento ne cita di estranei ai dati si chiede una correzione; se persistono il report esce con un avviso.
 */
public final class MonthlyReport {

    private MonthlyReport() {
    }

    /** Esito della generazione; unsupported è vuota se tutti i numeri del commento risultano nei dati. */
    public record Result(KpiComment comment, List<String> unsupported, boolean regenerated) {

        public Result {
            unsupported = List.copyOf(unsupported);
        }

        public boolean verified() {
            return unsupported.isEmpty();
        }
    }

    public static Result generate(LlmClient llm, KpiSnapshot snapshot) {
        List<ChatMessage> messages = CommentKpi.conversation(snapshot.table());
        CommentKpi.Answer first = CommentKpi.ask(llm, messages);
        List<String> bad = check(first.comment(), snapshot);
        if (bad.isEmpty()) {
            return new Result(first.comment(), bad, false);
        }
        List<ChatMessage> correction = new ArrayList<>(messages);
        correction.add(ChatMessage.assistant(first.raw()));
        correction.add(ChatMessage.user("Questi numeri non sono presenti nei dati: " + String.join("; ", bad)
                + ". Correggi usando solo i valori forniti e rispondi solo con il JSON."));
        try {
            KpiComment second = CommentKpi.ask(llm, correction).comment();
            return new Result(second, check(second, snapshot), true);
        } catch (IllegalArgumentException invalid) {
            return new Result(first.comment(), bad, true);     // meglio il primo commento, segnalato, che nessun report
        }
    }

    private static List<String> check(KpiComment comment, KpiSnapshot snapshot) {
        String text = comment.sintesi() + "\n" + String.join("\n", comment.daVerificare());
        return NumberGuard.unsupported(text, snapshot.numbers(), snapshot.percentages());
    }

    public static String markdown(KpiSnapshot snapshot, Result result, String modelDescription) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Report di ").append(KpiSnapshot.label(snapshot.month())).append("\n\n");
        if (!result.verified()) {
            sb.append("> **Da rivedere.** Il commento cita numeri che non risultano nei dati: ")
              .append(String.join("; ", result.unsupported())).append(".\n\n");
        }
        sb.append("## KPI calcolati dal database\n\n");
        sb.append("| Negozio | Fatturato (€) | Variazione sul mese precedente |\n|---|---:|---:|\n");
        for (KpiSnapshot.Row r : snapshot.stores()) {
            sb.append(String.format(java.util.Locale.ITALY, "| %s | %,.2f | %s |%n", r.name(), r.revenue(),
                    KpiSnapshot.percent(r.changePct())));
        }
        sb.append(String.format(java.util.Locale.ITALY, "| **Totale catena** | **%,.2f** | **%s** |%n", snapshot.total(),
                KpiSnapshot.percent(snapshot.totalChangePct())));
        sb.append("\n## Commento\n\n").append(result.comment().sintesi()).append("\n\n");
        sb.append("Tendenza indicata dal modello: ").append(result.comment().tendenza()).append(".\n");
        if (!result.comment().daVerificare().isEmpty()) {
            sb.append("\nDa verificare:\n\n");
            result.comment().daVerificare().forEach(v -> sb.append("- ").append(v).append('\n'));
        }
        sb.append("\n---\n\n");
        sb.append("Commento generato da un sistema di intelligenza artificiale: ").append(modelDescription).append(". ");
        sb.append(result.verified()
                ? "Il controllo automatico ha trovato nei dati tutti i numeri citati"
                : "Il controllo automatico ha trovato numeri senza riscontro");
        sb.append(result.regenerated() ? " (dopo una richiesta di correzione)" : "");
        sb.append("; non verifica che ogni numero sia attribuito al negozio giusto né il segno delle variazioni.\n");
        return sb.toString();
    }

    /** Scrive il report in {@code <cartella>/report-aaaa-mm.md}. */
    public static Path write(Path folder, KpiSnapshot snapshot, Result result, String modelDescription) throws IOException {
        Files.createDirectories(folder);
        Path file = folder.resolve("report-" + snapshot.month() + ".md");
        Files.writeString(file, markdown(snapshot, result, modelDescription), StandardCharsets.UTF_8);
        return file;
    }
}
