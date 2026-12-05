package io.github.auticad.retail.ai;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Commento ai KPI di un mese, come richiesto al modello in prompts/kpi-commentary.txt. */
public record KpiComment(String sintesi, String tendenza, List<String> daVerificare) {

    static final Set<String> TENDENZE = Set.of("crescita", "stabile", "calo");
    static final int MAX_DA_VERIFICARE = 2;

    public KpiComment {
        daVerificare = List.copyOf(daVerificare);
    }

    /**
     * Parsing più validazione dei campi. Con il «JSON mode» il fornitore garantisce un JSON ben formato,
     * non che abbia i campi giusti: quel controllo spetta al codice.
     *
     * @throws IllegalArgumentException con il motivo, che si può rimandare al modello per un secondo tentativo
     */
    public static KpiComment parse(String json) {
        JsonNode root = ModelJson.object(json);
        String sintesi = ModelJson.text(root, "sintesi");
        if (sintesi.isEmpty()) {
            throw new IllegalArgumentException("campo \"sintesi\" mancante o vuoto");
        }
        String tendenza = ModelJson.text(root, "tendenza").toLowerCase(Locale.ROOT);
        if (!TENDENZE.contains(tendenza)) {
            throw new IllegalArgumentException("campo \"tendenza\" non ammesso: '" + tendenza
                    + "' (valori: crescita, stabile, calo)");
        }
        List<String> daVerificare = new ArrayList<>();
        JsonNode list = root.path("daVerificare");
        if (!list.isMissingNode() && !list.isNull() && !list.isArray()) {
            throw new IllegalArgumentException("campo \"daVerificare\" non è una lista");
        }
        for (JsonNode item : list) {
            if (item.isTextual() && !item.asText().isBlank() && daVerificare.size() < MAX_DA_VERIFICARE) {
                daVerificare.add(item.asText().strip());
            }
        }
        return new KpiComment(sintesi, tendenza, daVerificare);
    }
}
