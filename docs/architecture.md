# Architettura dell'agente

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

- Il modello può ignorare gli strumenti e rispondere a memoria: il prompt lo vieta, ma non c'è un controllo automatico
  dei numeri nella risposta (arriverà con la valutazione sulle 20 domande).
- Un modello piccolo (`gemma3:1b`) sbaglia spesso formato e numeri; i test verificano il ciclo, non la qualità del modello.
- La stima dei token della memoria (4 caratteri per token) è approssimata.
