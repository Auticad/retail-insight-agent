package io.github.auticad.retail.rag;

import io.github.auticad.retail.exception.DatabaseException;

import java.util.List;
import java.util.Set;

/** Dove si conservano i vettori e come si cercano i più vicini a una domanda. */
public interface VectorStore {

    /** Sostituisce tutti i frammenti di un documento: rilanciare l'indicizzazione non crea duplicati. */
    void replaceSource(String source, String model, List<Embedded> chunks) throws DatabaseException;

    /** I {@code k} frammenti più simili al vettore (normalizzato), dal più al meno simile. */
    List<ScoredChunk> search(float[] query, int k) throws DatabaseException;

    int count() throws DatabaseException;

    /** I modelli di embedding con cui sono stati calcolati i vettori conservati. */
    Set<String> models() throws DatabaseException;

    /** I documenti presenti, in ordine alfabetico. */
    List<String> sources() throws DatabaseException;
}
