package io.github.auticad.retail.agent;

import io.github.auticad.retail.service.CategoryKpi;
import io.github.auticad.retail.service.MonthOverMonth;
import io.github.auticad.retail.service.MonthlyRevenue;
import io.github.auticad.retail.service.ProductRank;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Gli strumenti di analisi che l'agente può usare sui dati dei negozi.
 *
 * Regole di progetto: pochi strumenti con scopi distinti, nomi che dicono cosa fanno, parametri esplicitati con descrizioni,
 * risultati già aggregati (poche righe) e con chiavi chiare. Il modello non vede mai SQL né ha modo di scriverlo.
 */
public final class RetailTools {

    private static final int DEFAULT_LIMIT = 5;
    private static final int MAX_LIMIT = 20;

    private final RetailData data;

    public RetailTools(RetailData data) {
        this.data = data;
    }

    public List<Tool> all() {
        return List.of(listStores(), monthlyRevenue(), monthOverMonth(), topProductsByMargin(), marginByCategory());
    }

    Tool listStores() {
        return Tool.of("list_stores",
                "Elenca i negozi della catena con il loro codice (store_id) e la città. Usalo per sapere quali negozi esistono "
                        + "e per trovare il codice di un negozio a partire dalla città.",
                JsonSchema.object().build(),
                args -> storeNames().entrySet().stream()
                        .map(e -> row("store_id", e.getKey(), "city", e.getValue()))
                        .toList());
    }

    Tool monthlyRevenue() {
        return Tool.of("monthly_revenue",
                "Fatturato in euro di ogni negozio in ogni mese. Con store_id e/o month restringe il risultato. "
                        + "Non calcola variazioni percentuali: per quelle usa month_over_month.",
                JsonSchema.object()
                        .string("store_id", "Codice del negozio (per esempio S1); ottienilo da list_stores", false)
                        .month("month", "Mese da leggere", false)
                        .build(),
                args -> {
                    String store = Args.optionalText(args, "store_id").map(String::toUpperCase).orElse(null);
                    YearMonth month = Args.optionalMonth(args, "month").orElse(null);
                    if (store != null) {
                        requireStore(store);
                    }
                    return data.revenueByStoreAndMonth().stream()
                            .filter(r -> store == null || r.storeId().equals(store))
                            .filter(r -> month == null || YearMonth.from(r.month()).equals(month))
                            .map(RetailTools::revenueRow)
                            .toList();
                });
    }

    Tool monthOverMonth() {
        return Tool.of("month_over_month",
                "Per un mese: il fatturato di ogni negozio, la variazione percentuale rispetto al mese precedente "
                        + "(change_pct, negativa se il negozio è in calo) e la posizione in classifica (rank, 1 = primo).",
                JsonSchema.object()
                        .month("month", "Mese da analizzare", true)
                        .string("store_id", "Codice del negozio per limitare la risposta a uno solo (opzionale)", false)
                        .build(),
                args -> {
                    YearMonth month = Args.month(args, "month");
                    String store = Args.optionalText(args, "store_id").map(String::toUpperCase).orElse(null);
                    if (store != null) {
                        requireStore(store);
                    }
                    List<Map<String, Object>> rows = data.monthOverMonth().stream()
                            .filter(r -> YearMonth.from(r.month()).equals(month))
                            .filter(r -> store == null || r.storeId().equals(store))
                            .map(RetailTools::momRow)
                            .toList();
                    if (rows.isEmpty()) {
                        throw new IllegalArgumentException("nessun dato per il mese " + month + ": i mesi disponibili sono " + availableMonths());
                    }
                    return rows;
                });
    }

    Tool topProductsByMargin() {
        return Tool.of("top_products_by_margin",
                "I prodotti con il margine in euro più alto in un periodo, in ordine decrescente.",
                JsonSchema.object()
                        .date("from", "Primo giorno del periodo (incluso)", true)
                        .date("to", "Ultimo giorno del periodo (incluso)", true)
                        .integer("limit", "Quanti prodotti restituire (predefinito " + DEFAULT_LIMIT + ")", 1, MAX_LIMIT, false)
                        .build(),
                args -> {
                    LocalDate from = Args.date(args, "from");
                    LocalDate to = Args.date(args, "to");
                    Args.period(from, to);
                    int limit = Args.integer(args, "limit", 1, MAX_LIMIT, DEFAULT_LIMIT);
                    return data.topProductsByMargin(from, to, limit).stream().map(RetailTools::productRow).toList();
                });
    }

    Tool marginByCategory() {
        return Tool.of("margin_by_category",
                "Fatturato, margine in euro e margine percentuale (margin_pct) per categoria di prodotto in un periodo, "
                        + "dal margine percentuale più alto.",
                JsonSchema.object()
                        .date("from", "Primo giorno del periodo (incluso)", true)
                        .date("to", "Ultimo giorno del periodo (incluso)", true)
                        .build(),
                args -> {
                    LocalDate from = Args.date(args, "from");
                    LocalDate to = Args.date(args, "to");
                    Args.period(from, to);
                    return data.marginByCategory(from, to).stream().map(RetailTools::categoryRow).toList();
                });
    }

    // ----- supporto -----

    private Map<String, String> storeNames() throws Exception {
        Map<String, String> out = new TreeMap<>();
        for (MonthlyRevenue r : data.revenueByStoreAndMonth()) {
            out.putIfAbsent(r.storeId(), r.city());
        }
        return out;
    }

    private void requireStore(String storeId) throws Exception {
        Set<String> known = storeNames().keySet();
        if (!known.contains(storeId)) {
            throw new IllegalArgumentException("negozio sconosciuto: " + storeId + ". Codici validi: " + String.join(", ", known)
                    + " (usa list_stores per le città)");
        }
    }

    private String availableMonths() throws Exception {
        return data.monthOverMonth().stream().map(r -> YearMonth.from(r.month()).toString())
                .distinct().sorted().collect(Collectors.joining(", "));
    }

    private static Map<String, Object> row(Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            m.put((String) keyValues[i], keyValues[i + 1]);
        }
        return m;
    }

    private static Map<String, Object> revenueRow(MonthlyRevenue r) {
        return row("store_id", r.storeId(), "city", r.city(), "month", YearMonth.from(r.month()).toString(), "revenue", r.revenue());
    }

    private static Map<String, Object> momRow(MonthOverMonth r) {
        // change_pct è null nel primo mese: l'assenza resta null, non diventa 0
        return row("store_id", r.storeId(), "month", YearMonth.from(r.month()).toString(), "revenue", r.revenue(),
                "change_pct", r.changePct(), "rank", r.rank());
    }

    private static Map<String, Object> productRow(ProductRank r) {
        return row("sku", r.sku(), "name", r.name(), "margin", r.value());
    }

    private static Map<String, Object> categoryRow(CategoryKpi r) {
        return row("category", r.category(), "revenue", r.revenue(), "margin", r.margin(), "margin_pct", r.marginPct(), "skus", r.skus());
    }
}
