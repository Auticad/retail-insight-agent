package io.github.auticad.retail.rag;

import java.util.Objects;

/** Un frammento insieme al suo vettore (già normalizzato a lunghezza 1). */
public record Embedded(Chunk chunk, float[] vector) {

    public Embedded {
        Objects.requireNonNull(chunk, "frammento obbligatorio");
        Objects.requireNonNull(vector, "vettore obbligatorio");
        if (vector.length == 0) {
            throw new IllegalArgumentException("vettore vuoto");
        }
    }
}
