package io.github.auticad.retail.agent;

/**
 * Esercizio 25.4: la validazione sta nel codice. Prima di eseguire, scrivi su carta il messaggio che ti aspetti per
 * ciascuna riga; poi lancia e confronta.
 */
public class Es25Validazione {

    public static void main(String[] args) {
        ToolBox scatola = new ToolBox(Es.strumenti());
        String[][] prove = {
                {"monthly_revenue", "{\"store_id\":\"S9\"}"},
                {"monthly_revenue", "{\"month\":\"novembre\"}"},
                {"monthly_revenue", "{\"month\":\"2026-11\", \"store_id\":\"s3\"}"},
                {"top_products_by_margin", "{\"from\":\"2026-11-01\"}"},
                {"top_products_by_margin", "{\"from\":\"01/11/2026\",\"to\":\"2026-11-30\"}"},
                {"top_products_by_margin", "{\"from\":\"2026-11-30\",\"to\":\"2026-11-01\"}"},
                {"top_products_by_margin", "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\",\"limit\":50}"},
                {"month_over_month", "{\"month\": \"2026-11\""},
                {"month_over_month", "{\"month\":\"2026-11\"} grazie!"},
                {"cancella_tutto", "{}"},
        };
        for (String[] prova : prove) {
            ToolBox.Outcome esito = scatola.execute(prova[0], prova[1]);
            System.out.println(prova[0] + " " + prova[1]);
            System.out.println("   -> " + (esito.failed() ? "ERRORE " : "ok     ") + abbrevia(esito.content()));
        }
    }

    private static String abbrevia(String testo) {
        return testo.length() <= 150 ? testo : testo.substring(0, 150) + "...";
    }
}
