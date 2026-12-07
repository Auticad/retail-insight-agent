package io.github.auticad.retail.agent;

import io.github.auticad.retail.repository.JdbcAnalyticsRepository;

import java.time.LocalDate;
import java.util.List;

/**
 * Preparazione comune degli esercizi della guida F. Le classi Es23..., Es25... eccetera hanno un metodo main e si avviano
 * da Eclipse con «Run As > Java Application». Non sono test: i nomi non finiscono in Test o IT, quindi Maven non le esegue.
 */
final class Es {

    /** Una data fissa rende gli output riproducibili e uguali a quelli scritti nella guida. */
    static final LocalDate OGGI = LocalDate.of(2026, 12, 7);

    private Es() {
    }

    /** I dati veri, letti con l'utente di sola lettura (agent_ro): serve il database acceso e la migrazione V3 applicata. */
    static RetailData dati() {
        return RetailData.from(new JdbcAnalyticsRepository(AgentDb.readOnlyFromEnv()));
    }

    static List<Tool> strumenti() {
        return new RetailTools(dati()).all();
    }

    static String prompt() {
        return Prompts.dataAnalyst(OGGI, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30));
    }

    static Tool strumento(String nome) {
        return strumenti().stream().filter(t -> t.name().equals(nome)).findFirst().orElseThrow();
    }

    static void stampa(AgentResult r) {
        r.steps().forEach(System.out::println);
        System.out.println("RISPOSTA: " + r.answer());
        System.out.println("(chiamate al modello: " + r.modelCalls() + ", strumenti: " + r.toolCalls() + ", completo: " + r.complete() + ")");
    }
}
