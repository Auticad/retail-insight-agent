package io.github.auticad.retail.rag;

import java.util.Locale;

/**
 * Le poche operazioni sui vettori che servono alla ricerca semantica.
 *
 * Con vettori normalizzati (lunghezza 1) il prodotto scalare coincide con il coseno dell'angolo tra i due:
 * è la misura di somiglianza che usano sia lo store in memoria sia pgvector (operatore {@code <=>}, distanza = 1 - coseno).
 */
public final class Vectors {

    private Vectors() {
    }

    /** Lo stesso vettore diviso per la sua lunghezza; un vettore di soli zeri non ha direzione e viene rifiutato. */
    public static float[] normalize(float[] v) {
        double sum = 0;
        for (float x : v) {
            sum += (double) x * x;
        }
        double length = Math.sqrt(sum);
        if (length == 0 || Double.isNaN(length)) {
            throw new IllegalArgumentException("un vettore nullo non si può normalizzare");
        }
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = (float) (v[i] / length);
        }
        return out;
    }

    public static double dot(float[] a, float[] b) {
        if (a.length != b.length) {
            throw new IllegalArgumentException("dimensioni diverse: " + a.length + " e " + b.length
                    + " (i vettori vengono da modelli di embedding diversi?)");
        }
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += (double) a[i] * b[i];
        }
        return sum;
    }

    /** Coseno tra due vettori qualunque (non servono già normalizzati). */
    public static double cosine(float[] a, float[] b) {
        return dot(normalize(a), normalize(b));
    }

    /** La scrittura che pgvector si aspetta: {@code [0.1,0.2,...]}, con il punto decimale qualunque sia la lingua del sistema. */
    public static String toLiteral(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.ROOT, "%.8f", v[i]));
        }
        return sb.append(']').toString();
    }
}
