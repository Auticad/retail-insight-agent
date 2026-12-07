package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.PromptTemplate;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Il prompt di sistema dell'agente sui dati. Il testo sta in {@code src/main/resources/prompts/data-analyst.txt},
 * modificabile e versionabile come un file qualunque; qui si compilano solo le variabili che cambiano a ogni avvio.
 * La data di oggi è indispensabile: senza, il modello non sa che cosa significhi «il mese scorso».
 */
public final class Prompts {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALIAN);

    private Prompts() {
    }

    public static String dataAnalyst(LocalDate today, LocalDate dataFrom, LocalDate dataTo) {
        return PromptTemplate.load("data-analyst").render(Map.of(
                "today", FORMAT.format(today),
                "from", FORMAT.format(dataFrom),
                "to", FORMAT.format(dataTo)));
    }
}
