package io.github.auticad.retail;

import io.github.auticad.retail.assistant.AgentModes;
import io.github.auticad.retail.assistant.Answer;
import io.github.auticad.retail.assistant.AssistantFactory;
import io.github.auticad.retail.assistant.InsightAssistant;
import io.github.auticad.retail.agent.Agent;
import io.github.auticad.retail.agent.AgentDb;
import io.github.auticad.retail.agent.AgentResult;
import io.github.auticad.retail.agent.AgentRunner;
import io.github.auticad.retail.agent.AgentStep;
import io.github.auticad.retail.agent.ChatSession;
import io.github.auticad.retail.agent.JdbcMemoryStore;
import io.github.auticad.retail.agent.JsonActionAgent;
import io.github.auticad.retail.agent.Prompts;
import io.github.auticad.retail.agent.ReactAgent;
import io.github.auticad.retail.agent.RetailData;
import io.github.auticad.retail.agent.RetailTools;
import io.github.auticad.retail.agent.Tool;
import io.github.auticad.retail.agent.ToolChatClient;
import io.github.auticad.retail.agent.ToolLlm;
import io.github.auticad.retail.agent.ToolsNotSupportedException;
import io.github.auticad.retail.agent.TokenWindowMemory;
import io.github.auticad.retail.agent.TraceLog;
import io.github.auticad.retail.ai.CommentKpi;
import io.github.auticad.retail.ai.KpiComment;
import io.github.auticad.retail.ai.KpiSnapshot;
import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.LlmException;
import io.github.auticad.retail.ai.MonthlyReport;
import io.github.auticad.retail.ai.NumberGuard;
import io.github.auticad.retail.ai.OpenAiCompatibleClient;
import io.github.auticad.retail.ai.Review;
import io.github.auticad.retail.ai.ReviewClassifier;
import io.github.auticad.retail.ai.ReviewFile;
import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.db.JdbcSalesWriter;
import io.github.auticad.retail.exception.DataImportException;
import io.github.auticad.retail.exception.DatabaseException;
import io.github.auticad.retail.exception.InsufficientStockException;
import io.github.auticad.retail.io.ConsoleCharset;
import io.github.auticad.retail.io.ConsoleIO;
import io.github.auticad.retail.io.CsvReportWriter;
import io.github.auticad.retail.model.PerishableProduct;
import io.github.auticad.retail.rag.EmbeddingClient;
import io.github.auticad.retail.rag.OpenAiEmbeddingClient;
import io.github.auticad.retail.rag.PgVectorStore;
import io.github.auticad.retail.rag.RagService;
import io.github.auticad.retail.model.Product;
import io.github.auticad.retail.model.Sale;
import io.github.auticad.retail.model.Store;
import io.github.auticad.retail.pricing.Bundle;
import io.github.auticad.retail.pricing.BuyXPayY;
import io.github.auticad.retail.pricing.PercentOffPromo;
import io.github.auticad.retail.pricing.Promotion;
import io.github.auticad.retail.pricing.PromotionCalculator;
import io.github.auticad.retail.repository.JdbcAnalyticsRepository;
import io.github.auticad.retail.repository.Repository;
import io.github.auticad.retail.service.CategoryKpi;
import io.github.auticad.retail.service.KpiCalculator;
import io.github.auticad.retail.service.MonthOverMonth;
import io.github.auticad.retail.service.MonthlyRevenue;
import io.github.auticad.retail.service.PeriodComparison;
import io.github.auticad.retail.service.ProductRank;
import io.github.auticad.retail.service.RainImpact;
import io.github.auticad.retail.service.RankingMetric;
import io.github.auticad.retail.service.SalesAnalytics;
import io.github.auticad.retail.service.StoreRevenue;
import io.github.auticad.retail.service.WeatherSalesAnalysis;
import io.github.auticad.retail.service.WeeklyReport;
import io.github.auticad.retail.source.CsvSalesSource;
import io.github.auticad.retail.source.DemoData;
import io.github.auticad.retail.source.GeneratedSalesSource;
import io.github.auticad.retail.source.ImportResult;
import io.github.auticad.retail.source.JdbcSalesSource;
import io.github.auticad.retail.weather.City;
import io.github.auticad.retail.weather.DailyWeather;
import io.github.auticad.retail.weather.StoreLocations;
import io.github.auticad.retail.weather.WeatherClient;
import io.github.auticad.retail.weather.WeatherException;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Scanner;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Retail Insight Agent: menu da console.
 *
 * App si occupa solo di input, menu e output. Il dominio sta in model, i dati in source e repository,
 * i calcoli in service e pricing. Ogni voce del menu è protetta: un errore viene spiegato
 * e il menu riparte, non termina il programma.
 */
public class App {

    static final String VERSIONE = "1.0.0";
    static final Path FILE_VENDITE = Path.of("data", "sales.csv");
    static final Path CARTELLA_REPORT = Path.of("output");
    static final Path FILE_RECENSIONI = Path.of("data", "reviews.csv");
    private static final double TEMPERATURA_LLM = 0.1;      // bassa: commenti e classificazioni devono essere stabili
    private static final int MAX_ERRORI_MOSTRATI = 5;
    static final Path CARTELLA_LOG = Path.of("logs");
    static final Path CARTELLA_DOCUMENTI = Path.of("docs", "company");
    private static final int MAX_GIRI_AGENTE = 8;
    private static final int TOKEN_MEMORIA_AGENTE = 2_000;

    private final ConsoleIO io;
    private final LocalDate oggi;
    private final Path fileVendite;
    private final Db db;
    private final WeatherClient meteo;
    private final Supplier<LlmClient> modello;
    private final ConfigurazioneAgente agente;
    private final Path cartellaReport;
    private final Repository<Product, String> prodotti;
    private final Repository<Store, String> negozi;
    private List<Sale> vendite;              // non final: la voce 13 cambia sorgente a programma acceso
    private SalesAnalytics analytics;

    App(ConsoleIO io, LocalDate oggi, Path fileVendite) {
        this(io, oggi, fileVendite, Db.fromEnv(), WeatherClient.openMeteo());
    }

    App(ConsoleIO io, LocalDate oggi, Path fileVendite, Db db, WeatherClient meteo) {
        this(io, oggi, fileVendite, db, meteo,
                () -> OpenAiCompatibleClient.fromEnv(TEMPERATURA_LLM, true), CARTELLA_REPORT);
    }

    /**
     * Costruttore completo: database, servizio meteo e modello arrivano da fuori, così i test li sostituiscono.
     * Il modello è un Supplier perché si crea solo quando serve: una LLM_BASE_URL errata non deve impedire
     * l'avvio del programma.
     */
    App(ConsoleIO io, LocalDate oggi, Path fileVendite, Db db, WeatherClient meteo,
        Supplier<LlmClient> modello, Path cartellaReport) {
        this(io, oggi, fileVendite, db, meteo, modello, cartellaReport, ConfigurazioneAgente.daAmbiente());
    }

    /**
     * Ciò che serve solo all'agente e all'assistente: il modello con gli strumenti, il database di sola lettura,
     * la cartella delle tracce, il modello che scrive testo libero, quello degli embedding e la cartella dei documenti.
     *
     * @param modelloStrumenti creato solo quando serve, come {@code modello}
     * @param dbSolaLettura    il database visto dagli strumenti: un utente che può leggere ma non scrivere
     * @param cartellaLog      dove si scrive il registro delle richieste
     * @param modelloTesto     lo stesso modello senza il formato JSON forzato: compone e riscrive le risposte
     * @param embedding        il modello che trasforma i testi in vettori (si crea solo quando serve)
     * @param cartellaDocumenti i documenti aziendali da indicizzare
     */
    record ConfigurazioneAgente(Supplier<ToolLlm> modelloStrumenti, Db dbSolaLettura, Path cartellaLog,
                                Supplier<LlmClient> modelloTesto, Supplier<EmbeddingClient> embedding, Path cartellaDocumenti) {

        /** Per i test e per l'uso di tutti i giorni: modello di testo, embedding e documenti arrivano dall'ambiente. */
        ConfigurazioneAgente(Supplier<ToolLlm> modelloStrumenti, Db dbSolaLettura, Path cartellaLog) {
            this(modelloStrumenti, dbSolaLettura, cartellaLog, () -> OpenAiCompatibleClient.fromEnv(TEMPERATURA_LLM, false),
                    OpenAiEmbeddingClient::fromEnv, CARTELLA_DOCUMENTI);
        }

        static ConfigurazioneAgente daAmbiente() {
            return new ConfigurazioneAgente(() -> ToolChatClient.fromEnv(TEMPERATURA_LLM), AgentDb.readOnlyFromEnv(), CARTELLA_LOG);
        }
    }

    App(ConsoleIO io, LocalDate oggi, Path fileVendite, Db db, WeatherClient meteo,
        Supplier<LlmClient> modello, Path cartellaReport, ConfigurazioneAgente agente) {
        this.agente = agente;
        this.io = io;
        this.oggi = oggi;
        this.fileVendite = fileVendite;
        this.db = db;
        this.meteo = meteo;
        this.modello = modello;
        this.cartellaReport = cartellaReport;
        this.prodotti = DemoData.productRepository(oggi);
        this.negozi = DemoData.storeRepository();
        impostaVendite(caricaVendite(fileVendite));
    }

    /** Rende attive le vendite indicate e ricostruisce l'analisi; segnala i record che non si riescono a collegare. */
    private void impostaVendite(List<Sale> nuove) {
        this.vendite = nuove;
        this.analytics = new SalesAnalytics(nuove, prodotti, negozi);
        if (!analytics.anomalies().isEmpty()) {
            io.println("Attenzione: vendite con negozio o SKU sconosciuti, escluse dalle analisi: " + analytics.anomalies());
        }
    }

    public static void main(String[] args) {
        java.nio.charset.Charset console = ConsoleCharset.detect().orElse(null);
        java.io.PrintStream out = System.out;
        Scanner in;
        if (console == null) {
            in = new Scanner(System.in);
        } else {
            out = new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, console);
            in = new Scanner(System.in, console);
        }
        ConsoleIO io = new ConsoleIO(in, out);
        io.println("=== Retail Insight Agent v" + VERSIONE + " ===");
        new App(io, LocalDate.now(), FILE_VENDITE).run();
    }

    /** Carica il CSV; se non è leggibile prosegue con vendite generate, così il menu resta utilizzabile. */
    private List<Sale> caricaVendite(Path file) {
        CsvSalesSource csv = new CsvSalesSource(file);
        try {
            ImportResult res = csv.read();
            io.println(String.format(Locale.ITALY, "%,d vendite caricate da %s, %d righe scartate.",
                    res.sales().size(), file, res.errors().size()));
            res.errors().stream().limit(MAX_ERRORI_MOSTRATI).forEach(e -> io.println("  " + e));
            if (res.errors().size() > MAX_ERRORI_MOSTRATI) {
                io.println("  ... e altre " + (res.errors().size() - MAX_ERRORI_MOSTRATI));
            }
            return res.sales();
        } catch (DataImportException e) {
            GeneratedSalesSource riserva = new GeneratedSalesSource(600, 42L, prodotti.findAll(), negozi.findAll(),
                    LocalDate.of(2026, 11, 1), 30);
            io.println("Impossibile leggere le vendite: " + e.getMessage());
            io.println("Uso " + riserva.description() + ".");
            return riserva.load();
        }
    }

    void run() {
        int scelta = -1;
        while (scelta != 0) {
            stampaMenu();
            try {
                scelta = io.readInt("Scelta: ", 0, 21);
                esegui(scelta);
            } catch (NoSuchElementException e) {
                io.println("Input terminato.");          // Ctrl+Z / Ctrl+D: non c'è più nulla da leggere
                return;
            } catch (IllegalArgumentException | IOException | DataImportException | DatabaseException e) {
                io.println("Errore: " + e.getMessage()); // l'operazione fallisce, il menu no
            } catch (WeatherException e) {
                io.println("Servizio meteo non disponibile: " + e.getMessage());
            } catch (LlmException e) {
                io.println("Modello linguistico non disponibile: " + e.getMessage());
            }
        }
    }

    private void esegui(int scelta) throws IOException, DataImportException, DatabaseException {
        switch (scelta) {
            case 1 -> stampaCatalogo();
            case 2 -> kpiProdotto();
            case 3 -> calcolaSconto();
            case 4 -> reportSettimanale();
            case 5 -> fatturatoPerNegozio();
            case 6 -> classificaProdotti();
            case 7 -> marginePerCategoria();
            case 8 -> confrontoPeriodi();
            case 9 -> simulaPromozioni();
            case 10 -> venditaAlBanco();
            case 11 -> esportaReport();
            case 12 -> venditeEMeteo();
            case 13 -> cambiaSorgente();
            case 14 -> importaCsvNelDatabase();
            case 15 -> analisiDalDatabase();
            case 16 -> commentaKpi();
            case 17 -> analizzaRecensioni();
            case 18 -> reportMensile();
            case 19 -> chiediAllAgente();
            case 20 -> indicizzaDocumenti();
            case 21 -> chiediAllAssistente();
            case 0 -> io.println("Arrivederci.");
            default -> io.println("Scelta non prevista: " + scelta);  // non raggiungibile grazie a readInt
        }
    }

    private void stampaMenu() {
        io.println("");
        io.println(" 1) Catalogo prodotti");
        io.println(" 2) KPI di un prodotto");
        io.println(" 3) Calcolo sconto su uno scontrino");
        io.println(" 4) Report settimanale dei negozi");
        io.println(" 5) Fatturato e margine per negozio");
        io.println(" 6) Classifica prodotti");
        io.println(" 7) Margine per categoria");
        io.println(" 8) Confronto tra due periodi");
        io.println(" 9) Simulatore promozioni");
        io.println("10) Vendita al banco");
        io.println("11) Esporta report in CSV");
        io.println("12) Vendite e meteo di un negozio");
        io.println("13) Sorgente dati: CSV / database");
        io.println("14) Importa il CSV nel database");
        io.println("15) Analisi calcolate dal database");
        io.println("16) Commenta i KPI del mese (modello AI)");
        io.println("17) Analizza recensioni (modello AI)");
        io.println("18) Report mensile verificato (modello AI)");
        io.println("19) Chiedi all'agente (modello AI e strumenti)");
        io.println("20) Indicizza i documenti aziendali (embedding e pgvector)");
        io.println("21) Chiedi all'assistente (dati e documenti)");
        io.println(" 0) Esci");
    }

    // ----- anagrafiche e cassa -----

    private void stampaCatalogo() {
        io.println("Prezzi del " + oggi);
        io.println(String.format("%-6s %-24s %-11s %9s %9s %8s %7s",
                "SKU", "Nome", "Categoria", "Listino", "Oggi", "Marg. %", "Scorte"));
        for (Product p : prodotti.findAll()) {
            String nota = (p instanceof PerishableProduct pp) ? "  scade " + pp.getExpiry() : "";
            io.println(String.format(Locale.ITALY, "%-6s %-24s %-11s %9.2f %9.2f %8.2f %7d%s",
                    p.getSku(), p.getName(), p.getCategory(), p.getPrice(), p.priceOn(oggi),
                    KpiCalculator.marginePercentuale(p), p.getStock(), nota));
        }
    }

    private void kpiProdotto() {
        Product p = scegliProdotto();
        int quantita = io.readInt("Quantità venduta: ", 1, 1_000_000);
        io.println(p.describe());
        io.println(euro("Fatturato", KpiCalculator.fatturato(p, quantita)));
        io.println(euro("Margine", KpiCalculator.margine(p, quantita)));
        io.println(String.format(Locale.ITALY, "%-12s %12.2f %%", "Margine %", KpiCalculator.marginePercentuale(p)));
        io.println(euro("Magazzino", p.stockValue()) + "  (valore al costo di " + p.getStock() + " pezzi)");
    }

    private void calcolaSconto() {
        BigDecimal importo = io.readDecimal("Importo dello scontrino (€): ");
        int perc = KpiCalculator.scontoPercentuale(importo);
        BigDecimal sconto = KpiCalculator.importoSconto(importo, perc);
        io.println(String.format("Fascia di sconto: %d%%", perc));
        io.println(euro("Sconto", sconto));
        io.println(euro("Da pagare", importo.subtract(sconto)));
    }

    private void simulaPromozioni() {
        Product p = scegliProdotto();
        int quantita = io.readInt("Quantità: ", 1, 1_000);
        BigDecimal prezzo = p.priceOn(oggi);             // polimorfismo: i deperibili hanno già il loro prezzo
        if (prezzo.signum() == 0) {
            io.println("Prodotto scaduto: non vendibile.");
            return;
        }
        List<Promotion> promozioni = List.of(
                new PercentOffPromo(20),
                new BuyXPayY(3, 2),
                new Bundle(2, prezzo.multiply(new BigDecimal("1.70")).setScale(2, RoundingMode.HALF_UP)));

        io.println(p.describe() + ", " + quantita + " pezzi a " + formatoEuro(prezzo));
        io.println(euro("Senza promo", prezzo.multiply(BigDecimal.valueOf(quantita))));
        for (Promotion promo : promozioni) {
            io.println(euro(promo.label(), PromotionCalculator.total(promo, quantita, prezzo))
                    + "  risparmio " + formatoEuro(PromotionCalculator.saving(promo, quantita, prezzo)));
        }
        promozioni.stream()
                .min(Comparator.comparing(pr -> PromotionCalculator.total(pr, quantita, prezzo)))
                .ifPresent(best -> io.println("Promozione più conveniente: " + best.label()));
    }

    private void venditaAlBanco() {
        Product p = scegliProdotto();
        BigDecimal prezzo = p.priceOn(oggi);
        if (prezzo.signum() == 0) {
            io.println("Prodotto scaduto: non vendibile.");
            return;
        }
        int quantita = io.readInt("Quantità (disponibili " + p.getStock() + "): ", 1, 1_000);
        try {
            p.sell(quantita);
            io.println(euro("Incasso", prezzo.multiply(BigDecimal.valueOf(quantita))));
            io.println("Scorte rimaste di " + p.getSku() + ": " + p.getStock());
        } catch (InsufficientStockException e) {
            io.println(String.format("Vendita annullata: richiesti %d pezzi di %s, disponibili %d.",
                    e.getRequested(), e.getSku(), e.getAvailable()));
        }
    }

    /** Chiede lo SKU finché non corrisponde a un prodotto: findById restituisce un Optional. */
    private Product scegliProdotto() {
        while (true) {
            String sku = io.readNonBlank("SKU del prodotto (es. FE-01, vedi catalogo): ").toUpperCase(Locale.ROOT);
            Optional<Product> trovato = prodotti.findById(sku);
            if (trovato.isPresent()) {
                return trovato.get();
            }
            io.println("SKU sconosciuto: " + sku);
        }
    }

    // ----- analisi sulle vendite -----

    private void reportSettimanale() {
        LocalDate predefinito = WeeklyReport.lastFullWeekMonday(vendite).orElse(oggi);
        LocalDate giorno = io.readDate("Un giorno della settimana da analizzare", predefinito);
        LocalDate lunedi = giorno.minusDays(giorno.getDayOfWeek().getValue() - 1L);
        io.print(WeeklyReport.genera(vendite, negozi, lunedi));
    }

    private void fatturatoPerNegozio() {
        Periodo periodo = leggiPeriodo();
        List<StoreRevenue> righe = analytics.revenueByStore(periodo.dal(), periodo.al());
        io.println(String.format("%-14s %-9s %14s %13s %8s %10s", "Negozio", "Città", "Fatturato", "Margine", "Marg.%", "€ al mq"));
        for (StoreRevenue r : righe) {
            io.println(String.format(Locale.ITALY, "%-14s %-9s %,14.2f %,13.2f %8.2f %,10.2f",
                    r.name(), r.city(), r.revenue(), r.margin(), r.marginPct(), r.revenuePerSqm()));
        }
        BigDecimal totale = righe.stream().map(StoreRevenue::revenue).reduce(BigDecimal.ZERO, BigDecimal::add);
        io.println(String.format(Locale.ITALY, "%-24s %,14.2f", "Catena", totale));
    }

    private void classificaProdotti() {
        Periodo periodo = leggiPeriodo();
        RankingMetric[] metriche = RankingMetric.values();
        for (int i = 0; i < metriche.length; i++) {
            io.println((i + 1) + ") " + metriche[i].label());
        }
        RankingMetric metrica = metriche[io.readInt("Metrica: ", 1, metriche.length) - 1];
        int n = io.readInt("Quanti prodotti (1-12): ", 1, 12);
        List<ProductRank> top = analytics.topProducts(periodo.dal(), periodo.al(), metrica, n);
        String formato = metrica == RankingMetric.QUANTITY ? "%2d. %-6s %-22s %,12.0f" : "%2d. %-6s %-22s %,12.2f €";
        for (int i = 0; i < top.size(); i++) {
            ProductRank r = top.get(i);
            io.println(String.format(Locale.ITALY, formato, i + 1, r.sku(), r.name(), r.value()));
        }
    }

    private void marginePerCategoria() {
        Periodo periodo = leggiPeriodo();
        io.println(String.format("%-12s %14s %13s %8s %4s", "Categoria", "Fatturato", "Margine", "Marg.%", "SKU"));
        for (CategoryKpi k : analytics.marginByCategory(periodo.dal(), periodo.al())) {
            io.println(String.format(Locale.ITALY, "%-12s %,14.2f %,13.2f %8.2f %4d",
                    k.category(), k.revenue(), k.margin(), k.marginPct(), k.skus()));
        }
    }

    private void confrontoPeriodi() {
        YearMonth ultimo = YearMonth.from(analytics.lastDate().orElse(oggi));
        YearMonth precedente = ultimo.minusMonths(1);
        io.println("Periodo 1");
        LocalDate f1 = io.readDate("  dal", precedente.atDay(1));
        LocalDate t1 = io.readDate("  al", precedente.atEndOfMonth());
        io.println("Periodo 2");
        LocalDate f2 = io.readDate("  dal", ultimo.atDay(1));
        LocalDate t2 = io.readDate("  al", ultimo.atEndOfMonth());
        io.println(String.format("%-7s %-9s %14s %14s %9s", "Negozio", "Città", "Periodo 1", "Periodo 2", "Var. %"));
        for (PeriodComparison c : analytics.comparePeriods(f1, t1, f2, t2)) {
            io.println(String.format(Locale.ITALY, "%-7s %-9s %,14.2f %,14.2f %+9.2f",
                    c.storeId(), c.city(), c.revenue1(), c.revenue2(), c.changePct()));
        }
    }

    private void esportaReport() throws IOException {
        Periodo periodo = leggiPeriodo();
        String suffisso = periodo.dal() + "_" + periodo.al() + ".csv";
        Path negoziCsv = CsvReportWriter.writeStoreRevenue(
                analytics.revenueByStore(periodo.dal(), periodo.al()), cartellaReport.resolve("negozi_" + suffisso));
        Path categorieCsv = CsvReportWriter.writeCategoryKpi(
                analytics.marginByCategory(periodo.dal(), periodo.al()), cartellaReport.resolve("categorie_" + suffisso));
        io.println("Report scritti: " + negoziCsv.toAbsolutePath());
        io.println("                " + categorieCsv.toAbsolutePath());
    }

    // ----- meteo e database (guida D) -----

    /** Incasso medio dei giorni di pioggia contro quello dei giorni asciutti, per un negozio e un mese. */
    private void venditeEMeteo() {
        String id = io.readNonBlank("Negozio (es. S1, vedi voce 5): ").toUpperCase(Locale.ROOT);
        Optional<Store> negozio = negozi.findById(id);
        if (negozio.isEmpty()) {
            io.println("Negozio sconosciuto: " + id);
            return;
        }
        Optional<City> citta = StoreLocations.forStore(negozio.get());
        if (citta.isEmpty()) {
            io.println("Coordinate non note per " + negozio.get().getCity() + ": impossibile chiedere il meteo.");
            return;
        }
        LocalDate predefinito = analytics.lastDate().orElse(oggi);
        YearMonth mese = YearMonth.from(io.readDate("Un giorno del mese da analizzare", predefinito));
        // l'archivio non ha il futuro: oltre ieri non c'è nulla da chiedere
        LocalDate fine = mese.atEndOfMonth().isAfter(oggi.minusDays(1)) ? oggi.minusDays(1) : mese.atEndOfMonth();
        if (fine.isBefore(mese.atDay(1))) {
            io.println("Il mese di " + nomeMese(mese) + " non è ancora iniziato: non c'è meteo storico da confrontare.");
            return;
        }
        Map<LocalDate, DailyWeather> meteoMese = meteo.daily(citta.get(), mese.atDay(1), fine);
        RainImpact r = WeatherSalesAnalysis.rainImpact(vendite, id, mese, meteoMese);

        io.println(negozio.get().getName() + " (" + negozio.get().getCity() + "), " + nomeMese(mese));
        io.println(String.format(Locale.ITALY, "Giorni di pioggia (oltre %.1f mm): %2d   incasso medio %,10.2f €",
                DailyWeather.RAIN_THRESHOLD_MM, r.rainyDays(), r.avgRainyRevenue()));
        io.println(String.format(Locale.ITALY, "Giorni asciutti:                  %2d   incasso medio %,10.2f €",
                r.dryDays(), r.avgDryRevenue()));
        if (r.comparable()) {
            io.println(String.format(Locale.ITALY, "Differenza nei giorni di pioggia: %+.2f %%", r.differencePct()));
        } else {
            io.println("Confronto non calcolabile: servono almeno un giorno di pioggia e uno asciutto.");
        }
        int senzaDato = mese.lengthOfMonth() - r.rainyDays() - r.dryDays();
        if (senzaDato > 0) {
            io.println(senzaDato + " giorni senza dato meteo (futuri o non ancora pubblicati): esclusi dal confronto.");
        }
        io.println("Si osserva una correlazione, non una causa: un mese è un campione piccolo.");
        io.println(WeatherClient.ATTRIBUTION);
    }

    private static String nomeMese(YearMonth mese) {
        return mese.getMonth().getDisplayName(TextStyle.FULL, Locale.ITALY) + " " + mese.getYear();
    }

    /** Sceglie da dove arrivano le vendite su cui lavorano tutte le altre voci. */
    private void cambiaSorgente() throws DataImportException {
        io.println("1) CSV      " + fileVendite);
        io.println("2) Database " + db.describe());
        if (io.readInt("Sorgente: ", 1, 2) == 1) {
            impostaVendite(caricaVendite(fileVendite));
            return;
        }
        JdbcSalesSource sorgente = new JdbcSalesSource(db);
        List<Sale> dalDatabase = sorgente.load();
        if (dalDatabase.isEmpty()) {
            io.println("La tabella sales è vuota: importa prima il CSV (voce 14). Sorgente invariata.");
            return;
        }
        io.println(String.format(Locale.ITALY, "%,d vendite caricate da %s.", dalDatabase.size(), sorgente.description()));
        impostaVendite(dalDatabase);
    }

    /** Copia le vendite del CSV nella tabella sales, in una sola transazione: o tutte o nessuna. */
    private void importaCsvNelDatabase() throws DataImportException, DatabaseException {
        ImportResult csv = new CsvSalesSource(fileVendite).read();
        if (csv.sales().isEmpty()) {
            io.println("Nessuna vendita valida in " + fileVendite + ": niente da importare.");
            return;
        }
        io.println(String.format(Locale.ITALY, "%,d vendite valide, %d righe scartate in %s.",
                csv.sales().size(), csv.errors().size(), fileVendite));
        boolean sostituisci = io.readYesNo("Sostituire le vendite già presenti nel database (se no, si aggiungono)");
        int scritte = new JdbcSalesWriter(db).insertAll(csv.sales(), sostituisci);
        io.println(String.format(Locale.ITALY, "%,d vendite scritte in %s.", scritte, db.describe()));
    }

    /** Le quattro query di db/queries, eseguite dal database invece che in memoria. Richiedono lo schema v2. */
    private void analisiDalDatabase() throws DatabaseException {
        io.println("1) Fatturato per negozio e mese");
        io.println("2) Prodotti per margine");
        io.println("3) Margine per categoria");
        io.println("4) Variazione mensile e classifica negozi");
        int scelta = io.readInt("Analisi: ", 1, 4);
        JdbcAnalyticsRepository repo = new JdbcAnalyticsRepository(db);
        switch (scelta) {
            case 1 -> {
                io.println(String.format("%-7s %-9s %-8s %14s", "Negozio", "Città", "Mese", "Fatturato"));
                for (MonthlyRevenue m : repo.revenueByStoreAndMonth()) {
                    io.println(String.format(Locale.ITALY, "%-7s %-9s %-8s %,14.2f",
                            m.storeId(), m.city(), YearMonth.from(m.month()), m.revenue()));
                }
            }
            case 2 -> {
                Periodo periodo = leggiPeriodo();
                int n = io.readInt("Quanti prodotti (1-12): ", 1, 12);
                List<ProductRank> top = repo.topProductsByMargin(periodo.dal(), periodo.al(), n);
                for (int i = 0; i < top.size(); i++) {
                    ProductRank r = top.get(i);
                    io.println(String.format(Locale.ITALY, "%2d. %-6s %-22s %,12.2f €", i + 1, r.sku(), r.name(), r.value()));
                }
            }
            case 3 -> {
                Periodo periodo = leggiPeriodo();
                io.println(String.format("%-12s %14s %13s %8s %4s", "Categoria", "Fatturato", "Margine", "Marg.%", "SKU"));
                for (CategoryKpi k : repo.marginByCategory(periodo.dal(), periodo.al())) {
                    io.println(String.format(Locale.ITALY, "%-12s %,14.2f %,13.2f %8.2f %4d",
                            k.category(), k.revenue(), k.margin(), k.marginPct(), k.skus()));
                }
            }
            default -> {
                io.println(String.format("%-7s %-8s %14s %9s %5s", "Negozio", "Mese", "Fatturato", "Var. %", "Pos."));
                for (MonthOverMonth m : repo.monthOverMonth()) {
                    String variazione = m.hasChange()
                            ? String.format(Locale.ITALY, "%+9.2f", m.changePct())
                            : String.format("%9s", "n.d.");               // primo mese: non c'è un mese precedente
                    io.println(String.format(Locale.ITALY, "%-7s %-8s %,14.2f %s %5d",
                            m.storeId(), YearMonth.from(m.month()), m.revenue(), variazione, m.rank()));
                }
            }
        }
    }

    // ----- modello linguistico (guida E) -----

    /** I KPI li calcola il database; il modello li trasforma in un commento, che il codice valida. */
    private void commentaKpi() throws DatabaseException {
        KpiSnapshot kpi = leggiKpiDelMese();
        io.print(kpi.table());
        KpiComment c = CommentKpi.comment(apriModello(), kpi.table());
        io.println("");
        io.println("Tendenza: " + c.tendenza());
        io.println(c.sintesi());
        c.daVerificare().forEach(v -> io.println(" - " + v));
        List<String> estranei = NumberGuard.unsupported(
                c.sintesi() + "\n" + String.join("\n", c.daVerificare()), kpi.numbers(), kpi.percentages());
        if (!estranei.isEmpty()) {
            io.println("Attenzione, numeri senza riscontro nei dati: " + String.join("; ", estranei));
        }
        io.println("Testo generato da un modello AI: rileggilo. La voce 18 chiede anche la correzione e salva il report.");
    }

    private void analizzaRecensioni() throws DataImportException, IOException {
        List<Review> recensioni = ReviewFile.load(FILE_RECENSIONI);
        if (recensioni.isEmpty()) {
            io.println("Nessuna recensione in " + FILE_RECENSIONI + ".");
            return;
        }
        int n = io.readInt("Quante recensioni analizzare (1-" + recensioni.size() + "): ", 1, recensioni.size());
        ReviewClassifier classificatore = new ReviewClassifier(apriModello());
        List<Review> scelte = recensioni.subList(0, n);
        List<ReviewClassifier.Classification> esiti = new ArrayList<>();
        for (Review r : scelte) {
            try {
                esiti.add(classificatore.classify(r.text()));
            } catch (LlmException e) {
                if (esiti.isEmpty()) {
                    throw e;
                }
                // minuti di lavoro già fatti non si buttano: si prosegue con ciò che c'è, dichiarandolo
                io.println("Interrotto dopo " + esiti.size() + " recensioni su " + n + ": " + e.getMessage());
                break;
            }
            if (esiti.size() % 10 == 0) {
                io.println("  " + esiti.size() + "/" + n + " classificate");
            }
        }
        scelte = scelte.subList(0, esiti.size());
        stampaTabellaRecensioni(ReviewClassifier.crosstab(esiti));
        long daRivedere = esiti.stream().filter(ReviewClassifier.Classification::daRivedere).count();
        io.println("Da rivedere a mano (risposta del modello non accettata): " + daRivedere);
        Path file = CsvReportWriter.writeReviews(scelte, esiti, cartellaReport.resolve("recensioni_classificate.csv"));
        io.println("Dettaglio scritto in " + file.toAbsolutePath());
    }

    private void stampaTabellaRecensioni(Map<String, Map<String, Long>> tabella) {
        String intestazione = ReviewClassifier.SENTIMENT.stream()
                .map(s -> String.format("%9s", s)).collect(Collectors.joining(" "));
        io.println(String.format("%-10s %s", "Categoria", intestazione));
        for (String categoria : ReviewClassifier.CATEGORIE) {
            Map<String, Long> riga = tabella.getOrDefault(categoria, Map.of());
            String conteggi = ReviewClassifier.SENTIMENT.stream()
                    .map(s -> String.format("%9d", riga.getOrDefault(s, 0L))).collect(Collectors.joining(" "));
            io.println(String.format("%-10s %s", categoria, conteggi));
        }
    }

    /** Come la voce 16, ma controlla i numeri citati e salva il risultato in un file Markdown. */
    private void reportMensile() throws DatabaseException, IOException {
        KpiSnapshot kpi = leggiKpiDelMese();
        LlmClient llm = apriModello();
        MonthlyReport.Result esito = MonthlyReport.generate(llm, kpi);
        Path file = MonthlyReport.write(cartellaReport, kpi, esito, llm.describe());
        if (esito.verified()) {
            io.println("Tutti i numeri citati risultano nei dati" + (esito.regenerated() ? " (dopo una correzione)." : "."));
        } else {
            io.println("Attenzione, numeri senza riscontro nei dati: " + String.join("; ", esito.unsupported()));
        }
        io.println("Report scritto in " + file.toAbsolutePath() + ": rileggilo prima di inoltrarlo.");
    }

    private KpiSnapshot leggiKpiDelMese() throws DatabaseException {
        LocalDate giorno = io.readDate("Un giorno del mese da commentare", analytics.lastDate().orElse(oggi));
        Map<String, String> nomi = negozi.findAll().stream().collect(Collectors.toMap(Store::getId, Store::getName));
        return KpiSnapshot.of(new JdbcAnalyticsRepository(db).monthOverMonth(), YearMonth.from(giorno), nomi);
    }

    // ----- agente -----

    /**
     * Conversazione con l'agente. Tre modalità, per provare la stessa logica con modelli diversi:
     * 1 tool calling nativo (serve un modello con supporto agli strumenti, per esempio llama3.2),
     * 2 ReAct testuale e 3 azioni JSON (funzionano con qualunque modello, anche gemma3:1b).
     */
    private void chiediAllAgente() {
        io.println("Modalità: 1) tool calling nativo   2) ReAct testuale   3) azioni JSON");
        int modalita = io.readInt("Modalità: ", 1, 3);
        boolean memoriaLunga = io.readYesNo("Attivare la memoria a lungo termine (preferenze salvate sul database)?");
        String utente = valoreUtente();

        // gli strumenti sui dati usano l'utente di sola lettura; la memoria usa la connessione normale, con lo user_id fissato qui
        List<Tool> strumenti = new ArrayList<>(new RetailTools(RetailData.from(new JdbcAnalyticsRepository(agente.dbSolaLettura()))).all());
        if (memoriaLunga) {
            strumenti.addAll(new JdbcMemoryStore(db).toolsFor(utente));
        }
        String prompt = Prompts.dataAnalyst(oggi, analytics.firstDate().orElse(oggi), analytics.lastDate().orElse(oggi));
        if (memoriaLunga) {
            prompt += "\nAll'inizio di ogni conversazione chiama recall per conoscere le preferenze dell'utente e rispettale; "
                    + "quando l'utente esprime una preferenza stabile, salvala con remember.";
        }
        Consumer<AgentStep> mostra = passo -> io.println("  · " + passo);
        String nomeModello;
        AgentRunner runner;
        if (modalita == 3) {
            LlmClient llm = apriModello();
            nomeModello = llm.describe();
            runner = new JsonActionAgent(llm, strumenti, prompt, MAX_GIRI_AGENTE, mostra);
        } else {
            ToolLlm llm = agente.modelloStrumenti().get();
            nomeModello = llm.describe();
            io.println("Interrogo " + nomeModello + "; un modello locale può impiegare decine di secondi.");
            runner = modalita == 1
                    ? new Agent(llm, strumenti, prompt, MAX_GIRI_AGENTE, mostra)
                    : new ReactAgent(llm, strumenti, prompt, MAX_GIRI_AGENTE, mostra);
        }
        ChatSession sessione = new ChatSession(runner, new TokenWindowMemory(TOKEN_MEMORIA_AGENTE));
        TraceLog registro = new TraceLog(agente.cartellaLog());
        String etichetta = switch (modalita) {
            case 1 -> "tool calling";
            case 2 -> "react";
            default -> "azioni json";
        };

        io.println("Scrivi una domanda sui dati (invio vuoto per tornare al menu).");
        while (true) {
            String domanda = io.readOptional("Domanda> ");
            if (domanda.isEmpty()) {
                return;
            }
            try {
                AgentResult esito = sessione.ask(domanda);
                io.println(esito.answer());
                io.println(String.format(Locale.ITALY, "[%s: %d chiamate al modello, %d strumenti, %,d token in ingresso e %,d in uscita%s]",
                        etichetta, esito.modelCalls(), esito.toolCalls(), esito.inputTokens(), esito.outputTokens(),
                        esito.complete() ? "" : "; risposta INCOMPLETA"));
                registro.append(etichetta, nomeModello, domanda, esito);
            } catch (ToolsNotSupportedException e) {
                io.println(e.getMessage());
                return;                                  // riprovare con lo stesso modello darebbe lo stesso errore
            } catch (LlmException e) {
                io.println("Modello linguistico non disponibile: " + e.getMessage());
            }
        }
    }

    // ----- documenti e assistente -----

    /**
     * Legge i documenti aziendali, li divide in frammenti, calcola un vettore per ciascuno e li salva su pgvector.
     * Va rifatta a ogni modifica dei documenti e a ogni cambio del modello di embedding.
     */
    private void indicizzaDocumenti() throws IOException, DatabaseException {
        EmbeddingClient embedding = agente.embedding().get();
        io.println("Indicizzo i documenti di " + agente.cartellaDocumenti() + " con " + embedding + ".");
        if (!embedding.isLocal()) {
            io.println("Attenzione: il modello di embedding non è su questo computer, il testo dei documenti esce dal tuo perimetro.");
        }
        RagService rag = new RagService(embedding, new PgVectorStore(db, embedding.dimensions()));
        RagService.IndexReport report = rag.indexDirectory(agente.cartellaDocumenti());
        io.println(String.format(Locale.ITALY, "%d documenti, %d frammenti salvati.", report.documents(), report.chunks()));
        for (RagService.Quarantined q : report.quarantined()) {
            io.println("  IN QUARANTENA " + q.source() + " #" + q.index() + " (" + String.join("; ", q.reasons()) + "): da leggere prima di indicizzarlo");
        }
    }

    /**
     * Conversazione con l'assistente: un router smista la domanda ai dati, ai documenti o a entrambi.
     * Le modalità sono quelle dell'agente (1 tool calling, 2 ReAct, 3 azioni JSON).
     */
    private void chiediAllAssistente() throws DatabaseException {
        io.println("Modalità: 1) tool calling nativo   2) ReAct testuale   3) azioni JSON");
        String modalita = AgentModes.ALL.get(io.readInt("Modalità: ", 1, 3) - 1);
        EmbeddingClient embedding = agente.embedding().get();
        PgVectorStore vettori = new PgVectorStore(agente.dbSolaLettura(), embedding.dimensions());
        if (vettori.count() == 0) {
            io.println("Nessun documento indicizzato: usa prima la voce 20.");
            return;
        }
        RagService rag = new RagService(embedding, vettori);
        RetailData dati = RetailData.from(new JdbcAnalyticsRepository(agente.dbSolaLettura()));
        ToolLlm strumenti = agente.modelloStrumenti().get();
        LlmClient json = apriModello();
        Consumer<AgentStep> mostra = passo -> io.println("  · " + passo);
        InsightAssistant assistente = AssistantFactory.create(modalita, strumenti, json, agente.modelloTesto().get(), dati, rag,
                oggi, analytics.firstDate().orElse(oggi), analytics.lastDate().orElse(oggi), MAX_GIRI_AGENTE, mostra);
        TraceLog registro = new TraceLog(agente.cartellaLog());

        io.println("Scrivi una domanda sui dati o sulle regole aziendali (invio vuoto per tornare al menu).");
        while (true) {
            String domanda = io.readOptional("Domanda> ");
            if (domanda.isEmpty()) {
                return;
            }
            try {
                Answer risposta = assistente.ask(domanda);
                io.println(risposta.text());
                io.println(String.format(Locale.ITALY, "[rotta %s%s · %d chiamate al modello, %d strumenti, %,d token in ingresso e %,d in uscita%s]",
                        risposta.route(), risposta.routeFallback() ? " (ripiego)" : "", risposta.modelCalls(), risposta.toolCalls(),
                        risposta.inputTokens(), risposta.outputTokens(), risposta.complete() ? "" : "; risposta INCOMPLETA"));
                if (!risposta.sources().isEmpty()) {
                    io.println("Fonti: " + String.join(", ", risposta.sources()));
                }
                if (!risposta.verified()) {
                    io.println("ATTENZIONE: risposta non verificata. Numeri non spiegati dagli strumenti: " + risposta.unsupportedNumbers()
                            + "; documenti citati ma mai letti: " + risposta.unknownCitations() + ". Controllala prima di usarla.");
                }
                registro.append("assistente " + modalita, strumenti.describe(), domanda,
                        new AgentResult(risposta.text(), List.of(), risposta.modelCalls(), risposta.inputTokens(), risposta.outputTokens(),
                                risposta.complete() && risposta.verified()));
            } catch (ToolsNotSupportedException e) {
                io.println(e.getMessage());
                return;
            } catch (LlmException e) {
                io.println("Modello linguistico non disponibile: " + e.getMessage());
            }
        }
    }

    private static String valoreUtente() {
        String v = System.getenv("AGENT_USER");
        return v == null || v.isBlank() ? System.getProperty("user.name", "utente") : v.strip();
    }

    private LlmClient apriModello() {
        LlmClient llm = modello.get();
        io.println("Interrogo " + llm.describe() + "; un modello locale può impiegare decine di secondi.");
        if (!llm.isLocal()) {
            io.println("Attenzione: il modello non è su questo computer, i testi inviati escono dal tuo perimetro.");
        }
        return llm;
    }

    /** Intervallo di date con estremi inclusi. */
    private record Periodo(LocalDate dal, LocalDate al) {
    }

    /** Chiede un intervallo; i valori predefiniti coprono tutti i dati caricati. */
    private Periodo leggiPeriodo() {
        LocalDate dal = io.readDate("Dal", analytics.firstDate().orElse(oggi));
        LocalDate al = io.readDate("Al", analytics.lastDate().orElse(oggi));
        if (al.isBefore(dal)) {
            throw new IllegalArgumentException("la data finale " + al + " precede quella iniziale " + dal);
        }
        return new Periodo(dal, al);
    }

    // ----- output -----

    static String euro(String etichetta, BigDecimal valore) {
        return String.format(Locale.ITALY, "%-12s %,12.2f €", etichetta, valore);
    }

    static String formatoEuro(BigDecimal valore) {
        return String.format(Locale.ITALY, "%,.2f €", valore);
    }
}
