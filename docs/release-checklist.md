# Checklist di pubblicazione v1.0.0

Controlla ogni voce prima di creare il tag. Una voce non verificata non è spuntata.

| # | Controllo | Come si verifica | Fatto |
|---|---|---|---|
| 1 | `mvn verify` verde sul tuo PC, senza modello e senza rete | esegui il comando; con Docker spento i test `*IT` vengono saltati | [ ] |
| 2 | La CI su GitHub è verde sull'ultimo commit | pagina Actions; la CI non ha Ollama: i test non devono richiederlo | [ ] |
| 3 | Nessun segreto nel codice né nella cronologia | `git log -p -S "password" --all` e controllo di `.env`: deve essere in `.gitignore` | [ ] |
| 4 | `.env.example` ha solo valori di sviluppo | lettura del file | [ ] |
| 5 | Tutti i dati sono sintetici | README, sezione Dati; nessuna recensione o vendita reale | [ ] |
| 6 | Licenza MIT presente e dati meteo attribuiti a Open-Meteo (CC BY 4.0) | file `LICENSE`, sezione README | [ ] |
| 7 | `docs/evaluation.md` contiene numeri misurati, con data e modello | esegui `AssistantEvaluation`; non scrivere numeri a mano | [ ] |
| 8 | README: avvio rapido provato da una cartella vuota | `git clone` in una cartella nuova, poi i comandi del README | [ ] |
| 9 | Limiti dichiarati nel README | sezione Limiti: cosa non funziona o non è verificato | [ ] |
| 10 | Versione `1.0.0` in `pom.xml` e in `App.VERSIONE`, tag `v1.0.0` | `git tag v1.0.0` solo dopo i controlli 1-9 | [ ] |

Rimedio al controllo 3 se trovi un segreto: cambia subito la password (la cronologia pubblica non si può «ripulire» con certezza),
poi riscrivi la cronologia solo se il repository non è ancora condiviso.
