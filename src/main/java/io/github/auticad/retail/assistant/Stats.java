package io.github.auticad.retail.assistant;

/** Statistica minima per leggere una percentuale misurata su poche domande. */
public final class Stats {

    private static final double Z_95 = 1.96;

    private Stats() {
    }

    /**
     * Intervallo di Wilson al 95% per una proporzione: tra quali valori sta, con buona probabilità, la percentuale vera
     * di risposte corrette di cui {@code successes/total} è solo una misura. Con 10 domande 7/10 e 8/10 sono indistinguibili
     * (circa 40-89% e 49-94%); con 30 l'intervallo si restringe ma resta largo.
     *
     * @return {inferiore, superiore} tra 0 e 1
     */
    public static double[] wilson(int successes, int total) {
        if (total < 1 || successes < 0 || successes > total) {
            throw new IllegalArgumentException("successi " + successes + " su " + total);
        }
        double p = (double) successes / total;
        double z2 = Z_95 * Z_95;
        double denominator = 1 + z2 / total;
        double centre = (p + z2 / (2.0 * total)) / denominator;
        double half = Z_95 * Math.sqrt(p * (1 - p) / total + z2 / (4.0 * total * total)) / denominator;
        return new double[]{Math.max(0, centre - half), Math.min(1, centre + half)};
    }

    /** Probabilità che una catena di {@code steps} passi, ciascuno corretto con probabilità {@code p}, vada tutta bene. */
    public static double chain(double p, int steps) {
        if (p < 0 || p > 1 || steps < 0) {
            throw new IllegalArgumentException("probabilità o passi non validi: " + p + ", " + steps);
        }
        return Math.pow(p, steps);
    }
}
