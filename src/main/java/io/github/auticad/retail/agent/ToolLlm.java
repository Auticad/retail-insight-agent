package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.node.ArrayNode;

import java.util.List;

/**
 * Il modello visto dall'agente: riceve la cronologia (messaggi JSON, perché i messaggi con strumenti
 * non stanno nel semplice {@code ChatMessage}) e l'elenco degli strumenti, restituisce un {@link Turn}.
 * Nei test lo implementa un oggetto finto.
 */
public interface ToolLlm {

    /**
     * @param messages cronologia completa: l'API è senza stato
     * @param tools    strumenti offerti al modello; null o vuoto = nessuno (modello usato come chat normale)
     * @param stop     sequenze che interrompono la generazione; null o vuoto = nessuna
     */
    Turn chat(ArrayNode messages, List<Tool> tools, List<String> stop);

    /** Nome del modello e indirizzo, da mostrare all'utente; non contiene mai la chiave API. */
    default String describe() {
        return "modello non specificato";
    }
}
