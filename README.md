# Retail Insight Agent

![CI](https://github.com/Auticad/retail-insight-agent/actions/workflows/ci.yml/badge.svg)

Applicazione Java per l'analisi delle vendite di una catena di cinque negozi di abbigliamento.
Cresce settimana dopo settimana durante il corso «Sviluppatore Java e Agentic AI» (28 ottobre – 11 dicembre 2026):
dai KPI calcolati da console fino a un agente AI che risponde in linguaggio naturale interrogando il database
e i documenti interni, con le fonti citate.

**Stato:** versione 1.0.0-SNAPSHOT. Il programma legge le vendite da CSV o da PostgreSQL, confronta incassi e meteo
(Open-Meteo), calcola le analisi anche con query SQL e usa un modello linguistico per commentare i KPI,
classificare le recensioni e scrivere un report con i numeri verificati dal codice. Il resto arriva tappa dopo tappa.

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
| `v1.0.0` | 9–11 dic | RAG con pgvector, orchestrazione (router, specialisti, verifica), valutazione su 30 domande |

## Requisiti

- JDK 21 (es. Eclipse Temurin)
- Maven 3.9+
- Docker Desktop (backend WSL2 su Windows)
- Ollama con `llama3.1:8b` (o il più leggero `llama3.2`) e `nomic-embed-text` (ricerca nei documenti, voci 20 e 21)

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
Attenzione: se sul PC esiste una variabile utente `DB_PASSWORD` di un altro progetto, il programma la usa al posto del valore predefinito e l'accesso fallisce. La password di questo progetto si carica solo nella finestra con `.\carica-env.ps1` (legge il file `.env`, escluso da Git), mai come variabile utente di Windows.

## Avvio del database

```bash
cp .env.example .env
docker compose up -d
docker compose exec db psql -U retail -d retail -c "SELECT COUNT(*), SUM(quantity * unit_price) FROM sales"
```

Il risultato atteso è `5019 | 866593.63`. Gli script in `db/init` vengono eseguiti solo alla prima creazione del volume:
per ripartire da zero usa `docker compose down -v`.

### Se il database rifiuta la connessione

| Sintomo | Causa probabile | Rimedio |
|---|---|---|
| errore di password in una lingua diversa dall'inglese | sulla porta 5432 risponde un PostgreSQL installato nel sistema, non il container | fermare quel servizio e riavviare il container |
| `password authentication failed` | `DB_PASSWORD` non coincide con quella usata alla creazione del volume | eseguire `.\carica-env.ps1` nella finestra; il valore del `.env` deve coincidere con la password del database |
| `socket ... No such file or directory` subito dopo un riavvio | il server non è ancora pronto | attendere che il container sia `healthy` |
| fatturati raddoppiati, percentuali invariate | voce 14 usata aggiungendo i dati | rilanciare la voce 14 e scegliere di sostituire |

In PowerShell, per vedere chi ascolta sulla porta:

```powershell
Get-NetTCPConnection -LocalPort 5432 -State Listen | ForEach-Object { Get-Process -Id $_.OwningProcess }
```

`docker compose exec db psql` non chiede la password: il suo successo non dimostra che quella del programma sia giusta.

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

## Modello linguistico (voci 16-18)

```bash
ollama pull llama3.1:8b          # predefinito; su PC poco potenti: ollama pull llama3.2
ollama pull nomic-embed-text     # ricerca nei documenti (voci 20 e 21)
mvn -q compile exec:java
```

Il programma parla con l'API OpenAI-compatible: le variabili d'ambiente `LLM_BASE_URL`, `LLM_API_KEY` e `LLM_MODEL`
scelgono servizio e modello (valori predefiniti: Ollama in locale). Per un modello più leggero, in PowerShell:
`$env:LLM_MODEL="llama3.2:latest"`, oppure `gemma3:1b` per una semplice prova di funzionamento. Come per il database, il file `.env` non viene letto
dal programma. Se l'indirizzo non è locale il menu avvisa che i testi escono dal computer.

| Voce | Cosa fa | Richiede |
|---|---|---|
| 16 | commenta i KPI di un mese (JSON validato) e segnala numeri senza riscontro | database con V2, modello |
| 17 | classifica le recensioni di `data/reviews.csv` e salva `output/recensioni_classificate.csv` | modello |
| 18 | scrive `output/report-aaaa-mm.md`, con una richiesta di correzione se compaiono numeri estranei | database con V2, modello |

I prompt stanno in [`src/main/resources/prompts/`](src/main/resources/prompts). Email, telefoni e tessere fedeltà
vengono sostituiti da segnaposto prima di inviare una recensione; i nomi di persona no.
Il controllo dei numeri non verifica che siano attribuiti al negozio giusto: il report va riletto.

La scelta del modello è documentata in [`docs/model-choice.md`](docs/model-choice.md). Per misurare:

```bash
mvn -q compile exec:java "-Dexec.mainClass=io.github.auticad.retail.tools.ModelEvaluation" "-Dexec.args=gemma3:1b llama3.2:1b llama3.2:latest"
```

## Agente (voce 19)

La voce 19 apre una conversazione con un agente che risponde alle domande sui dati chiamando strumenti
(`list_stores`, `monthly_revenue`, `month_over_month`, `top_products_by_margin`, `margin_by_category`):
non scrive SQL, sceglie uno strumento e ne legge il risultato. Architettura e decisioni: [`docs/architecture.md`](docs/architecture.md).

```powershell
# una sola volta, con il database acceso (container retail-db): V3 crea l'utente di sola lettura, V4 la tabella della memoria
Get-Content db\migrations\V3__agent_readonly.sql | docker exec -i retail-db psql -U retail -d retail -v ON_ERROR_STOP=1
Get-Content db\migrations\V4__agent_memory.sql   | docker exec -i retail-db psql -U retail -d retail -v ON_ERROR_STOP=1
mvn -q compile exec:java
```

| Modalità | Come funziona | Modelli adatti |
|---|---|---|
| 1 tool calling nativo | il modello restituisce le chiamate come JSON strutturato | solo modelli con supporto agli strumenti (es. `llama3.2`) |
| 2 ReAct testuale | il modello scrive `Thought / Action / Action Input`, il programma risponde con `Observation` | qualsiasi modello |
| 3 azioni JSON | il modello risponde con `{"action": ..., "input": ...}` | qualsiasi modello che sappia scrivere JSON |

`gemma3` (qualunque taglia) **non** supporta il tool calling su Ollama: la modalità 1 lo segnala con un messaggio chiaro
e il menu continua; le modalità 2 e 3 funzionano con `gemma3:1b` e servono a provare la logica dell'agente.
Un modello così piccolo sbaglia spesso formato e numeri: la correttezza delle risposte dipende dal modello, la correttezza
del ciclo (errori rimandati al modello, limite di giri, risultati troncati) è verificata dai test.

- Gli strumenti leggono con l'utente `agent_ro` (solo la vista `v_sales_enriched`, nessuna scrittura); cambia utente con
  `AGENT_DB_USER` e `AGENT_DB_PASSWORD`.
- La memoria a lungo termine (preferenze per utente, con scadenza e cancellazione) è opzionale e usa la connessione normale;
  l'utente è `AGENT_USER` oppure il nome dell'utente di Windows.
- Ogni richiesta è registrata in `logs/agent-aaaa-mm-gg.log` (cartella ignorata da Git): strumenti, argomenti, risultati abbreviati, token.

Il confronto tra le modalità su dieci domande si lancia con `mvn -q compile exec:java "-Dexec.mainClass=io.github.auticad.retail.tools.AgentComparison" "-Dexec.args=react json"`; il controllo del supporto agli strumenti con `...tools.ToolSupportCheck`. Il risultato è in `output/agent-comparison.md`.

## Documenti e assistente (voci 20 e 21)

La voce 20 legge i documenti di [`docs/company/`](docs/company), li divide in frammenti, calcola un vettore per ciascuno con
`nomic-embed-text` e li salva su PostgreSQL con l'estensione pgvector. La voce 21 apre una conversazione con l'assistente:
un router decide se la domanda riguarda i dati, i documenti o entrambi, due agenti specializzati cercano le prove, un compositore
scrive la risposta e il programma controlla che ogni numero e ogni fonte citata esistano davvero.

```powershell
# una sola volta (dopo V3 e V4). Richiede un PostgreSQL con pgvector: vedi il controllo sotto
Get-Content db\migrations\V5__doc_chunks.sql | docker exec -i retail-db psql -U retail -d retail -v ON_ERROR_STOP=1
ollama pull nomic-embed-text
mvn -q compile exec:java        # voce 20 (indicizza), poi voce 21 (assistente)
```

Controllo prima della migrazione V5: `docker exec retail-db psql -U retail -d retail -c "SELECT name, default_version FROM pg_available_extensions WHERE name = 'vector'"`
deve restituire una riga. Se è vuota il container usa l'immagine `postgres:16`, senza pgvector: va ricreato con `pgvector/pgvector:pg16`
(l'immagine di `docker-compose.yml`) e i dati ricaricati con la voce 14.

Ogni risposta è seguita da una riga con rotta, numero di chiamate al modello, strumenti usati e token, e dall'elenco delle fonti citate:

```text
[rotta BOTH · N chiamate al modello, N strumenti, N token in ingresso e N in uscita]
Fonti: policy-sconti.md
```

Se un numero della risposta non risulta dagli strumenti, dai documenti o dalla domanda, o se cita un documento che non è stato
letto, il programma riscrive la risposta una volta; se il problema resta, la stampa con un avviso «risposta non verificata».
Variabili: `EMBED_BASE_URL`, `EMBED_API_KEY`, `EMBED_MODEL`, `EMBED_DIM` (vedi `.env.example`).

**Documenti e sicurezza.** Un documento indicizzato è testo che il modello legge come se fosse affidabile: chi può modificarlo può
dare istruzioni al modello (indirect prompt injection). I frammenti che chiedono di ignorare le istruzioni o contengono indirizzi
vengono messi in quarantena e segnalati dalla voce 20; non è una difesa completa, è il primo filtro.

## Valutazione

Trenta domande con rotta e fatti attesi (`src/test/resources/eval/assistant-questions.csv`), scritte prima di guardare le risposte.

```powershell
mvn -q compile exec:java "-Dexec.mainClass=io.github.auticad.retail.tools.AssistantEvaluation" "-Dexec.args=react json"
```

Il risultato va in [`docs/evaluation.md`](docs/evaluation.md): risposte corrette con intervallo di Wilson al 95%, rotta giusta,
guasto più frequente per modalità. Finché non lo esegui sul tuo PC il file non contiene numeri.

| Modalità | Corrette (su 30) | Intervallo 95% | Rotta giusta | Guasto più frequente |
|---|---|---|---|---|
| da compilare con `docs/evaluation.md` | | | | |

## Limiti

- Con `gemma3:1b` l'assistente serve a provare la logica; la qualità delle risposte è bassa e va misurata, non presunta.
- La verifica controlla che i numeri e le fonti esistano, non che siano attribuiti alla cosa giusta.
- La soglia di somiglianza (0,5) va calibrata sul proprio modello e documenti.
- Un solo modello di embedding alla volta; cambiarlo richiede di rifare i vettori.

## Test

```bash
mvn test       # test unitari: nessuna rete, nessun database
mvn verify     # in più i test di integrazione (*IT) su un PostgreSQL usa e getta avviato da Testcontainers
```

I test di integrazione richiedono Docker acceso; se non lo è vengono saltati e `mvn verify` resta verde.
Nessun test usa Internet né un modello vero: il meteo viene letto da un file JSON di esempio, il modello è sostituito
da un oggetto finto e il client HTTP è provato contro un server locale.

## Struttura

```text
.github/workflows/ci.yml   build e test a ogni push
db/init/                   schema iniziale (v1), anagrafiche, caricamento vendite
db/migrations/             V2 schema v2; V3 utente agent_ro di sola lettura; V4 memoria dell'agente; V5 frammenti e vettori (pgvector)
db/queries/                query analitiche, una per file
db/reference/              schema completo della catena (esercizio, non usato dal programma)
data/sales.csv             vendite sintetiche set–nov 2026 (5.019 righe)
data/reviews.csv           50 recensioni inventate
docs/er-diagram.md         modello E-R e decisioni di modellazione
docs/model-choice.md       criteri, pesi e misure per la scelta del modello
docs/architecture.md       architettura di agente, RAG e assistente: componenti, flussi, decisioni, limiti
docs/evaluation.md         risultati della valutazione su 30 domande (generato dallo strumento)
docs/release-checklist.md  controlli prima di pubblicare v1.0.0
docs/company/              procedure aziendali usate dal RAG (guida F)
src/main/java/io/github/auticad/retail/
├── agent/                  agente: strumenti, tool calling, azioni JSON, ReAct, memoria, traccia
├── ai/                     client del modello, prompt, commento KPI, recensioni, report, valutazione
├── rag/                    frammenti, embedding, pgvector, quarantena, strumento di ricerca nei documenti
├── assistant/              router, specialisti, verifica di numeri e fonti, valutazione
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
quindi chiunque cloni il repository ottiene gli stessi numeri. Anche le recensioni sono inventate, compresi
email, telefoni e codici tessera di prova. Nessun dato personale o aziendale reale.

## Dati meteo

I dati meteo storici provengono da [Open-Meteo.com](https://open-meteo.com/) e sono distribuiti con licenza
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/): chi li mostra deve citare la fonte.
Il programma lo fa a ogni confronto tra vendite e meteo. L'uso gratuito dell'API è riservato a progetti non commerciali.

## Licenza

MIT, vedi [LICENSE](LICENSE).
