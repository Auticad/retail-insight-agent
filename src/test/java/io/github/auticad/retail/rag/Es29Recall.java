package io.github.auticad.retail.rag;

import io.github.auticad.retail.assistant.Stats;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Esercizio 29.6: prima di far rispondere un modello si misura se la ricerca porta il documento giusto. Per ogni domanda si sa
 * in anticipo quale documento la copre: recall@k è la quota di domande per cui quel documento compare tra i primi k frammenti.
 * Se il documento giusto non arriva al modello, nessun prompt può rimediare.
 */
public class Es29Recall {

    public static void main(String[] args) throws Exception {
        RagService rag = EsRag.indice(0.0);
        Map<String, String> attese = new LinkedHashMap<>();
        attese.put("Entro quanti giorni posso rendere un capo?", "policy-resi.md");
        attese.put("Posso rendere un costume da bagno?", "policy-resi.md");
        attese.put("Chi autorizza uno sconto oltre il 20%?", "policy-sconti.md");
        attese.put("A che ora aprono i negozi il sabato?", "orari-negozi.md");
        attese.put("Come si richiede un trasferimento di merce?", "trasferimenti-merce.md");
        attese.put("Per quanto tempo si conservano i dati dei clienti?", "privacy-clienti.md");
        attese.put("Ogni quanto si fa l'inventario?", "procedura-inventario.md");
        attese.put("Quanti euro restano in cassa a fine turno?", "cassa-e-contanti.md");
        attese.put("Quali sono le promozioni di fine anno?", "promozioni-fine-anno.md");
        int primo = 0;
        int primiTre = 0;
        for (Map.Entry<String, String> e : attese.entrySet()) {
            List<ScoredChunk> trovati = rag.searchAll(e.getKey(), 3);
            int posto = 0;
            for (int i = 0; i < trovati.size(); i++) {
                if (trovati.get(i).chunk().source().equals(e.getValue())) {
                    posto = i + 1;
                    break;
                }
            }
            primo += posto == 1 ? 1 : 0;
            primiTre += posto > 0 ? 1 : 0;
            System.out.printf(Locale.ITALY, "%-8s  %-52s  atteso %s%n", posto == 0 ? "ASSENTE" : "posto " + posto, e.getKey(), e.getValue());
        }
        int n = attese.size();
        System.out.printf(Locale.ITALY, "recall@1 = %d/%d (intervallo 95%%: %.0f%%-%.0f%%)%n", primo, n,
                100 * Stats.wilson(primo, n)[0], 100 * Stats.wilson(primo, n)[1]);
        System.out.printf(Locale.ITALY, "recall@3 = %d/%d (intervallo 95%%: %.0f%%-%.0f%%)%n", primiTre, n,
                100 * Stats.wilson(primiTre, n)[0], 100 * Stats.wilson(primiTre, n)[1]);
    }
}
