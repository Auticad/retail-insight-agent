package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;

import java.util.List;

/** Memoria a breve termine di una conversazione: ciò che si rimette nel contesto a ogni domanda. */
public interface ConversationMemory {

    /** I messaggi da anteporre alla nuova domanda, dal più vecchio al più recente. */
    List<ChatMessage> history();

    /** Registra uno scambio concluso (domanda e risposta finale). */
    void remember(String question, String answer);
}
