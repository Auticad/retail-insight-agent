package io.github.auticad.retail.rag;

/**
 * Un frammento trovato dalla ricerca, con la sua somiglianza alla domanda.
 *
 * @param score coseno tra domanda e frammento: 1 = stessa direzione, 0 = nessun legame, valori negativi = opposti
 */
public record ScoredChunk(Chunk chunk, double score) {
}
