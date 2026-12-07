package io.github.auticad.retail.agent;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Esercizio 25.5: un nuovo strumento, top_store(month). Il modello "scritto da te" (FakeToolLlm) lo chiama come farebbe
 * un modello vero con il tool calling; il programma esegue e rimanda il risultato.
 */
public class Es25TopStore {

    static Tool topStore(RetailData dati) {
        return Tool.of("top_store",
                "Restituisce il negozio con il fatturato più alto in un mese. Usalo per domande come «qual è il negozio migliore?».",
                JsonSchema.object().month("month", "Mese da analizzare", true).build(),
                args -> {
                    YearMonth mese = Args.month(args, "month");           // validazione già pronta: messaggio in italiano per il modello
                    return dati.monthOverMonth().stream()
                            .filter(r -> YearMonth.from(r.month()).equals(mese) && r.rank() == 1)
                            .findFirst()
                            .map(r -> Map.of("store_id", r.storeId(), "revenue", r.revenue()))
                            .orElseThrow(() -> new IllegalArgumentException("nessun dato per il mese " + mese));
                });
    }

    public static void main(String[] args) {
        RetailData dati = Es.dati();
        List<Tool> strumenti = new ArrayList<>(new RetailTools(dati).all());
        strumenti.add(topStore(dati));

        System.out.println("=== lo strumento da solo");
        ToolBox scatola = new ToolBox(List.of(topStore(dati)));
        for (String argomenti : List.of("{\"month\":\"2026-11\"}", "{\"month\":\"2027-01\"}", "{\"month\":\"novembre\"}", "{}")) {
            System.out.println(argomenti + " -> " + scatola.execute("top_store", argomenti).content());
        }

        System.out.println();
        System.out.println("=== dentro l'agente con tool calling");
        FakeToolLlm modello = new FakeToolLlm()
                .call("c1", "top_store", "{\"month\":\"2026-11\"}")
                .text("Il negozio con il fatturato più alto a novembre è S1 (Monza), con 78.659,48 euro.");
        Es.stampa(new Agent(modello, strumenti, Es.prompt(), 6, null).run("Qual è il negozio migliore a novembre?"));
        System.out.println("STRUMENTI OFFERTI AL MODELLO: " + modello.offeredTools.get(0));
    }
}
