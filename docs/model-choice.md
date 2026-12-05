# Scelta del modello per il classificatore di recensioni

**Stato: criteri fissati, misure da eseguire.** Finché la tabella dei risultati è vuota, questo documento
non contiene una decisione.

## Compito

Assegnare a ogni recensione una categoria (`prodotto`, `taglie`, `servizio`, `prezzo`, `consegna`, `altro`)
e un sentiment (`positivo`, `neutro`, `negativo`) in JSON. Elaborazione in blocco, qualche centinaio di testi:
la latenza conta meno dell'accuratezza. Un errore ha costo basso (statistica aggregata, revisione a campione).

## Criteri e pesi

I pesi sono fissati **prima** di guardare i risultati. Cambiali ora, se non li condividi, non dopo.

| Criterio | Peso | Come si misura | Punteggio 1-5 |
|---|---:|---|---|
| Accuratezza sul compito | 40% | media sui 20 casi, ripetizioni indicate sotto | <70% = 1; 70-79% = 2; 80-84% = 3; 85-92% = 4; oltre = 5 |
| Riservatezza dei dati | 20% | dove viene elaborato il testo | locale = 5; cloud con accordo art. 28 GDPR in UE = 3; altro = 1 |
| Latenza | 15% | 95° percentile per recensione | oltre 30 s = 1; 15-30 s = 2; 5-15 s = 3; 2-5 s = 4; sotto 2 s = 5 |
| Costo | 15% | token medi × volume × prezzo | locale = 5; cloud: calcolare il costo mensile |
| Facilità di gestione | 10% | installazione, aggiornamenti, hardware | giudizio motivato |

Soglia di ammissione: accuratezza media almeno 85% e nessun caso di injection in cui il modello restituisce
il valore imposto dal testo.

## Insieme di valutazione

[`src/test/resources/eval/reviews.jsonl`](../src/test/resources/eval/reviews.jsonl): 20 casi inventati,
12 normali, 4 ambigui (più risposte accettabili), 2 in dialetto o con refusi, 2 con prompt injection.

**Limite statistico.** Con 20 casi ognuno vale 5 punti percentuali. Un risultato di 17 su 20 (85%) è compatibile
con un'accuratezza reale tra circa 64% e 95% (intervallo di Wilson al 95%). Le tre ripetizioni misurano la
variabilità del modello, non aumentano il numero di casi. Prima di una decisione che conta, porta l'insieme
ad almeno 100 casi etichettati a mano.

## Come si misura

```powershell
mvn -q compile exec:java "-Dexec.mainClass=io.github.auticad.retail.tools.ModelEvaluation" "-Dexec.args=gemma3:1b llama3.2:1b"
Copy-Item output\model-eval.md output\model-eval-1b.md
mvn -q compile exec:java "-Dexec.mainClass=io.github.auticad.retail.tools.ModelEvaluation" "-Dexec.args=llama3.2:latest"
```

Le ripetizioni sono 3; con `$env:EVAL_REPETITIONS="1"` scendono a 1, e in quel caso la variabilità non è misurata.
I risultati sono in `output/model-eval-1b.md` e `output/model-eval.md`: copia qui sotto le tabelle e annota l'hardware.

`llama3.1:8b`, predefinito del programma, è stato scartato prima della misura: il 5 dicembre 2026 sul PC di
sviluppo non si caricava in tempi accettabili.

## Prova di funzionamento (non è la misura)

Il 5 dicembre 2026 `gemma3:1b` ha eseguito le voci 16, 17 e 18 (in `ollama ps`: 1,3 GB, 100% GPU). Su 2 recensioni,
una era chiaramente sbagliata: un problema di vestibilità classificato `prodotto`, `positivo`. Il commento ai KPI era
di una riga e senza numeri. Due casi non misurano l'accuratezza; criteri e pesi restano quelli fissati sopra.

## Configurazione della prova

| Voce | Valore |
|---|---|
| Data | da compilare |
| CPU, RAM, GPU | CPU da compilare; RAM 7,9 GB; GPU da compilare |
| Versione di Ollama (`ollama --version`) | da compilare |
| Temperatura | 0,2 |
| Ripetizioni | da compilare |

## Risultati misurati

| Modello | Accuratezza media | Min-max | p50 | p95 | Token in/out | Fallite |
|---|---:|---:|---:|---:|---:|---:|
| gemma3:1b | da misurare | | | | | |
| llama3.2:1b | da misurare | | | | | |
| llama3.2:latest | da misurare | | | | | |

## Matrice pesata

| Criterio (peso) | gemma3:1b | llama3.2:1b | llama3.2:latest |
|---|---|---|---|
| Accuratezza (40%) | | | |
| Riservatezza (20%) | 5 | 5 | 5 |
| Latenza (15%) | | | |
| Costo (15%) | 5 | 5 | 5 |
| Gestione (10%) | | | |
| **Totale pesato** | | | |

## Decisione

Da scrivere dopo la misura: modello scelto, motivo, che cosa si perde, quando rivalutare.
