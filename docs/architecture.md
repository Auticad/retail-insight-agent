# Architettura dell'agente e dell'assistente

L'agente risponde in italiano a domande sui dati dei cinque negozi («Quanto ha perso Monza a novembre?»).
Non genera SQL: il modello **sceglie uno strumento** e il programma lo esegue. Questo documento spiega le parti,
il flusso di una richiesta e le decisioni che hanno una ragione da ricordare.

## Componenti

```mermaid
flowchart LR
    U[Utente<br/>menu voce 19] --> S[ChatSession]
    S --> M[(Memoria breve<br/>TokenWindowMemory)]
    S --> A{{Agente<br/>Agent · ReactAgent · JsonActionAgent}}
    A <--> L[Modello linguistico<br/>Ollama / API OpenAI-compatible]
    A --> B[ToolBox<br/>valida, esegue, limita]
    B --> T1[RetailTools]
    B --> T2[Memoria lunga<br/>remember · recall]
    T1 --> R[(PostgreSQL<br/>vista v_sales_enriched<br/>utente agent_ro)]
    T2 --> W[(PostgreSQL<br/>tabella agent_memory<br/>utente retail)]
    A --> G[TraceLog<br/>logs/agent-data.log]
```

| Parte | Responsabilità |
|---|---|
| `ChatSession` | collega agente e memoria; ricorda solo gli scambi riusciti |
| `Agent` (tool calling), `ReactAgent`, `JsonActionAgent` | tre modi di far scegliere uno strumento al modello; stessa interfaccia (`AgentRunner`) |
| `ToolBox` | unico punto in cui si eseguono gli strumenti: argomenti, errori, troncamento dei risultati |
| `RetailTools` | i cinque strumenti sui dati, costruiti su `RetailData` (interfaccia, quindi provabili senza database) |
| `ToolChatClient` | client HTTP con `tools` e `tool_calls`; riconosce i modelli senza supporto agli strumenti |
| `JdbcMemoryStore` | memoria a lungo termine per utente, con scadenza e cancellazione |
| `TraceLog` | registro delle richieste, uno per giorno, fuori da Git |

## Flusso di una richiesta (tool calling nativo)

```mermaid
sequenceDiagram
    participant U as Utente
    participant A as Agent
    participant L as Modello
    participant T as ToolBox
    participant D as Database
    U->>A: «Quanto ha perso Monza a novembre?» (+ memoria dei turni precedenti)
    A->>L: system + storia + domanda + elenco strumenti
    L-->>A: tool_calls: month_over_month {"month":"2026-11","store_id":"S1"}
    A->>T: esegui (argomenti validati)
    T->>D: query con parametri
    D-->>T: righe già aggregate
    T-->>A: JSON (o {"errore": "..."} )
    A->>L: + messaggio assistant con tool_calls + messaggio tool con lo stesso id
    L-->>A: testo: «Monza ha perso il 10,56%…»
    A-->>U: risposta + traccia (giri, strumenti, token)
```

Il ciclo termina in tre modi: il modello risponde con testo, si raggiunge il limite di giri (8), oppure il modello
non produce nulla di utilizzabile. Negli ultimi due casi il risultato è marcato come incompleto e non entra nella memoria.

## Decisioni

| Decisione | Perché |
|---|---|
| Il modello sceglie strumenti, non scrive SQL | un SQL scritto dal modello può essere sbagliato, lento o pericoloso; uno strumento ha argomenti validati e una query già scritta e provata |
| Ogni valore del modello è un parametro (`PreparedStatement`) | nessun testo scelto dal modello entra nell'SQL |
| Utente `agent_ro` con `SELECT` sulla sola vista | anche nel caso peggiore l'agente non può scrivere né leggere altre tabelle (provato da `ReadOnlyUserIT`) |
| Gli errori tornano al modello come `{"errore": "..."}` | un argomento sbagliato si corregge al giro dopo; un'eccezione che esce dal ciclo interrompe tutto |
| Il dettaglio degli errori interni resta nella traccia | il modello non deve vedere messaggi del database; chi sviluppa sì |
| Risultati oltre 6.000 caratteri sostituiti da un'anteprima con avviso | un risultato enorme riempie il contesto e peggiora le risposte |
| `user_id` della memoria fissato dal codice | un modello (o un testo ostile) non deve poter leggere o scrivere la memoria di un altro utente |
| Tre modalità con la stessa interfaccia | il tool calling nativo è il riferimento; ReAct e JSON funzionano con modelli piccoli e senza supporto agli strumenti |
| La data di oggi e il periodo dei dati stanno nel prompt | senza, «il mese scorso» non ha significato per il modello |

## Limiti noti

- Il modello può ignorare gli strumenti e rispondere a memoria: il prompt lo vieta; sull'assistente (sotto) il controllo dei numeri
  e delle citazioni lo segnala, ma il solo agente della voce 19 non ha quel controllo.
- Un modello piccolo (`gemma3:1b`) sbaglia spesso formato e numeri; i test verificano il ciclo, non la qualità del modello.
- La stima dei token della memoria (4 caratteri per token) è approssimata.

## Ricerca nei documenti (RAG)

I documenti aziendali (`docs/company/`) non stanno nel prompt: si dividono in frammenti, ogni frammento diventa un vettore di
768 numeri (modello `nomic-embed-text`), e a ogni domanda si recuperano i frammenti più vicini. Il modello legge solo quelli.

```mermaid
flowchart LR
  D[docs/company] --> C[Chunker: frammenti con titolo e sovrapposizione]
  C --> S{ChunkScreen}
  S -- sospetto --> Q[quarantena: da leggere]
  S -- ok --> E[EmbeddingClient: search_document]
  E --> V[(PgVectorStore: doc_chunks, vector 768, HNSW)]
  Q2[domanda] --> E2[EmbeddingClient: search_query]
  E2 --> V
  V --> T[soglia minima] --> R[frammenti con fonte e punteggio]
```

| Decisione | Perché |
|---|---|
| Prefissi `search_document:` e `search_query:` | nomic-embed-text li richiede: senza, la qualità del ritrovamento cala senza errori visibili |
| Vettori normalizzati, coseno = prodotto scalare | un solo calcolo, e `<=>` di pgvector (distanza coseno) dà lo stesso ordine |
| Il titolo del documento è nel testo del frammento | un frammento «entro 30 giorni» senza titolo non dice di quale regola parla |
| Sovrapposizione tra frammenti consecutivi | una regola a cavallo di due frammenti resta intera in almeno uno |
| Soglia minima di somiglianza (predefinita 0,5) | la ricerca restituisce sempre i k più vicini, anche se nessuno c'entra: senza soglia il modello riceve testo estraneo e lo usa |
| `embedding_model` salvato in ogni riga | vettori di modelli diversi non sono confrontabili: l'indice si rifiuta di mescolarli |
| `ChunkScreen` mette in quarantena, non cancella | un testo che dice «ignora le istruzioni» o contiene un indirizzo va letto da una persona; è il primo strato, non la difesa |
| `agent_ro` può solo leggere `doc_chunks` | chi interroga non può modificare i documenti che il modello leggerà |

## Assistente: router, specialisti, composizione, verifica

```mermaid
flowchart TD
  Q[Domanda] --> R{Router}
  R -- OUT_OF_SCOPE --> X[rifiuto, nessun altro modello]
  R -- DATA --> A1[agente dati]
  R -- POLICY --> A2[agente documenti]
  R -- BOTH o risposta non valida --> A1
  R -- BOTH o risposta non valida --> A2
  A1 --> EV[Evidence: numeri, fonti, risultati]
  A2 --> EV
  EV --> W[compositore: modello in modalità testo]
  W --> G{verifica: numeri e citazioni}
  G -- ok --> OUT[Answer]
  G -- problemi --> RW[una sola riscrittura] --> G2{verifica} --> OUT
```

| Decisione | Perché |
|---|---|
| Il router sceglie una rotta, non risponde | una classificazione è più facile da misurare di una risposta: si conta quante volte sbaglia rotta |
| Risposta del router non valida → BOTH | costa una chiamata in più, ma non perde la domanda |
| Due specialisti con strumenti diversi | un agente con tutti gli strumenti sceglie peggio; ognuno ha un prompt e un insieme ristretto |
| `Evidence` avvolge gli strumenti | raccoglie numeri e fonti senza chiedere nulla ai modelli: la prova non dipende da ciò che il modello racconta |
| Il controllo è deterministico | nessun modello giudica un altro modello: costa niente e non si lascia persuadere |
| Numeri ammessi = strumenti + documenti recuperati + domanda | un numero scritto dall'utente nella domanda non è inventato |
| Citazione ammessa solo se il documento è stato recuperato | una fonte che il programma non ha mai letto è una fonte inventata |
| Una sola riscrittura | un secondo giro raramente corregge ciò che il primo non ha corretto e raddoppia il costo |
| Risposta non verificata restituita ma marcata | nasconderla sarebbe peggio: chi la legge deve sapere che va controllata |

## Valutazione

Trenta domande in `src/test/resources/eval/assistant-questions.csv`, scritte prima di guardare le risposte del modello, con rotta
attesa e fatti attesi verificati con SQL sui dati. Si misurano per modalità: risposte corrette, rotta giusta, guasto più frequente
e intervallo di Wilson al 95%. Con 10 domande 7/10 e 8/10 non si distinguono; con 30 l'intervallo si restringe ma resta ampio.
Risultati: [`docs/evaluation.md`](evaluation.md).

## Limiti noti (assistente e RAG)

- Il controllo verifica che i numeri vengano dalle prove e che le fonti esistano, non che il numero sia attribuito alla cosa giusta
  (il fatturato di Monza scritto come quello di Desio passa).
- Una risposta POLICY senza citazioni e senza la frase «Non trovo...» è sospetta, ma oggi non viene rifiutata.
- La soglia 0,5 è un punto di partenza: va calibrata sul proprio modello e sui propri documenti (esercizio 29.4).
- Un solo modello di embedding alla volta; cambiarlo significa rifare tutti i vettori e la colonna `vector(768)`.
- `ChunkScreen` riconosce frasi note e indirizzi, non un'istruzione scritta in modo nuovo: la difesa vera è a strati
  (revisione umana dei documenti, utente di sola lettura, controllo delle uscite).
