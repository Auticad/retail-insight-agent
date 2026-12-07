package io.github.auticad.retail.assistant;

import java.util.Locale;

/**
 * Esercizio 30.3: quanto vale «7 su 10»? L'intervallo di Wilson al 95% mostra che con 10 domande 7/10 e 8/10 non si distinguono
 * e che con 30 domande l'incertezza resta ampia. La seconda parte mostra l'errore composto: p^n per n passi in catena.
 */
public class Es30Wilson {

    public static void main(String[] args) {
        int[][] casi = {{7, 10}, {8, 10}, {21, 30}, {24, 30}, {27, 30}, {70, 100}, {80, 100}};
        System.out.println("successi/totale   percentuale   intervallo 95%");
        for (int[] c : casi) {
            double[] w = Stats.wilson(c[0], c[1]);
            System.out.printf(Locale.ITALY, "%3d/%-3d          %5.1f%%        da %4.1f%% a %4.1f%%%n", c[0], c[1], 100.0 * c[0] / c[1], 100 * w[0], 100 * w[1]);
        }
        System.out.println("\nprobabilità che 5 passi in catena riescano tutti:");
        for (double p : new double[]{0.99, 0.95, 0.90, 0.80}) {
            System.out.printf(Locale.ITALY, "p = %.2f a passo  ->  %5.1f%% su 5 passi, %5.1f%% su 10 passi%n", p, 100 * Stats.chain(p, 5), 100 * Stats.chain(p, 10));
        }
    }
}
