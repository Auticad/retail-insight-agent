package io.github.auticad.retail.agent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Supplier;

/**
 * Registro delle richieste all'agente, una cartella con un file di testo per giorno ({@code agent-AAAA-MM-GG.log}).
 * Serve a capire a posteriori perché l'agente ha risposto in un certo modo: che strumenti ha chiamato, con quali argomenti,
 * che cosa ha ricevuto. La cartella {@code logs/} è nel .gitignore: le domande degli utenti non vanno nel repository.
 * Una scrittura che fallisce non deve far fallire la risposta: la traccia è un aiuto, non una funzione.
 */
public final class TraceLog {

    private final Path folder;
    private final Supplier<LocalDateTime> clock;

    public TraceLog(Path folder) {
        this(folder, LocalDateTime::now);
    }

    TraceLog(Path folder, Supplier<LocalDateTime> clock) {
        this.folder = folder;
        this.clock = clock;
    }

    /** @return il file scritto, oppure null se la scrittura non è riuscita */
    public Path append(String modality, String model, String question, AgentResult result) {
        LocalDateTime now = clock.get();
        Path file = folder.resolve("agent-" + LocalDate.from(now) + ".log");
        StringBuilder text = new StringBuilder();
        text.append(now.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)).append(" | ").append(modality)
                .append(" | ").append(model).append('\n');
        text.append("  domanda: ").append(question.replace('\n', ' ')).append('\n');
        for (AgentStep s : result.steps()) {
            text.append("  ").append(s).append('\n');
        }
        text.append("  esito: ").append(result.complete() ? "completo" : "INCOMPLETO")
                .append(" | giri ").append(result.modelCalls())
                .append(" | strumenti ").append(result.toolCalls())
                .append(" | token ").append(result.inputTokens()).append('/').append(result.outputTokens()).append('\n');
        text.append("  risposta: ").append(result.answer().replace('\n', ' ')).append("\n\n");
        try {
            Files.createDirectories(folder);
            Files.writeString(file, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return file;
        } catch (IOException e) {
            return null;
        }
    }
}
