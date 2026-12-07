package io.github.auticad.retail.agent;

/**
 * Una richiesta del modello: «esegui questo strumento con questi argomenti».
 * {@code arguments} è una STRINGA che contiene JSON, non un oggetto: così la restituisce l'API, e può essere malformata.
 */
public record ToolCall(String id, String name, String arguments) {
}
