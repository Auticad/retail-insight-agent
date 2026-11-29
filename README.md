# Retail Insight Agent

![CI](https://github.com/Auticad/retail-insight-agent/actions/workflows/ci.yml/badge.svg)

Applicazione Java per l'analisi delle vendite di una catena di cinque negozi di abbigliamento.
Cresce settimana dopo settimana durante il corso «Sviluppatore Java e Agentic AI» (28 ottobre – 11 dicembre 2026):
dai KPI calcolati da console fino a un agente AI che risponde in linguaggio naturale interrogando il database
e i documenti interni, con le fonti citate.

**Stato:** versione 0.4.1. Il programma legge le vendite da CSV o da PostgreSQL, confronta incassi e meteo (Open-Meteo)
e calcola le analisi anche direttamente nel database con query SQL. Il resto arriva tappa dopo tappa, seguendo la roadmap.

## Roadmap

| Versione | Settimana | Contenuto |
|---|---|---|
| `v0.1.0` | 28–30 ott | Progetto Maven, KPI di un prodotto da console |
| `v0.2.0` | 2–6 nov | Menu, validazione, metodi, matrice delle vendite, prime classi di dominio |
| `v0.3.0` | 9–13 nov | Package, record, test JUnit, CI, gerarchia prodotti, collezioni, repository generico |
| `v0.4.0` | 16–20 nov | Eccezioni, import/export CSV, Stream API |
| `v0.4.1` | 16–20 nov | Client meteo HTTP/JSON, PostgreSQL e JDBC, modello E-R, schema v2 e query analitiche |
| `v0.5.0` | 23–27 nov | LLM locale con Ollama, client OpenAI-compatible, commento ai KPI, primo ciclo agentico |
| `v0.6.0` | 30 nov–4 dic | Schema normalizzato, tool calling, agente sui dati, memoria, ReAct |
| `v1.0.0` | 9–11 dic | RAG con pgvector, orchestrazione, valutazione su 20 domande |

## Requisiti

- JDK 21 (es. Eclipse Temurin)
- Maven 3.9+
- Docker Desktop (backend WSL2 su Windows)
- Ollama con `llama3.1:8b` e `nomic-embed-text` (dalla settimana 5)

## Avvio rapido

```bash
cp .env.example .env
docker compose up -d
mvn -q compile exec:java
```

Il menu parte dalle vendite di `data/sales.csv`. La voce 14 le copia nel database, la voce 13 cambia la sorgente dei dati
tra CSV e database, la voce 15 esegue le analisi come query SQL (richiede lo schema v2, vedi sotto).

Il programma legge `DB_URL`, `DB_USER` e `DB_PASSWORD` dalle **variabili d'ambiente**, non dal file `.env`
(quel file lo legge soltanto Docker Compose). Se non sono definite usa gli stessi valori di `.env.example`,
che sono quelli del container: in locale non serve impostare nulla.

## Avvio del database

```bash
cp .env.example .env
docker compose up -d
docker compose exec db psql -U retail -d retail -c "SELECT COUNT(*), SUM(quantity * unit_price) FROM sales"
```

Il risultato atteso è `5019 | 866593.63`. Gli script in `db/init` vengono eseguiti solo alla prima creazione del volume:
per ripartire da zero usa `docker compose down -v`.

### Schema v2 e query

Lo schema iniziale (v1) tiene la categoria come testo su `products`. La migrazione
[`db/migrations/V2__categories.sql`](db/migrations/V2__categories.sql) introduce la tabella `categories`,
il vincolo `unit_cost <= list_price` e la vista `v_sales_enriched`. Si applica una sola volta, in una transazione:

```bash
docker compose exec -T db psql -U retail -d retail -v ON_ERROR_STOP=1 < db/migrations/V2__categories.sql
```

Le query analitiche stanno in [`db/queries/`](db/queries), una per file, con scopo e parametri nel commento iniziale.
`JdbcAnalyticsRepository` le legge da lì: si possono provare con `psql` e sono le stesse che esegue il programma.
Il modello dei dati è descritto in [`docs/er-diagram.md`](docs/er-diagram.md).

## Test

```bash
mvn test       # test unitari: nessuna rete, nessun database
mvn verify     # in più i test di integrazione (*IT) su un PostgreSQL usa e getta avviato da Testcontainers
```

I test di integrazione richiedono Docker acceso; se non lo è vengono saltati e `mvn verify` resta verde.
Nessun test usa Internet: il meteo viene letto da un file JSON di esempio.

## Struttura

```text
.github/workflows/ci.yml   build e test a ogni push
db/init/                   schema iniziale (v1), anagrafiche, caricamento vendite
db/migrations/             V2__categories.sql: schema v2
db/queries/                query analitiche, una per file
db/reference/              schema completo della catena (esercizio, non usato dal programma)
data/sales.csv             vendite sintetiche set–nov 2026 (5.019 righe)
docs/er-diagram.md         modello E-R e decisioni di modellazione
docs/company/              procedure aziendali usate dal RAG (guida F)
src/main/java/io/github/auticad/retail/
├── weather/                client Open-Meteo, DailyWeather, City, StoreLocations
├── db/                     Db (connessioni), JdbcSalesWriter (import transazionale)
├── source/                 CsvSalesSource, JdbcSalesSource, ...
├── repository/             InMemoryRepository, JdbcAnalyticsRepository
├── service/                SalesAnalytics, WeatherSalesAnalysis, KpiCalculator, ...
└── util/                   Retry
src/test/java/io/github/auticad/retail/
```

## Dati

Tutti i dati sono **sintetici**: negozi, prodotti e vendite sono inventati e generati con seme fisso (2026),
quindi chiunque cloni il repository ottiene gli stessi numeri. Nessun dato personale o aziendale reale.

## Dati meteo

I dati meteo storici provengono da [Open-Meteo.com](https://open-meteo.com/) e sono distribuiti con licenza
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/): chi li mostra deve citare la fonte.
Il programma lo fa a ogni confronto tra vendite e meteo. L'uso gratuito dell'API è riservato a progetti non commerciali.

## Licenza

MIT, vedi [LICENSE](LICENSE).
