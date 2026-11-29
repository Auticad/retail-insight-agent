# Modello E-R della catena

Questo documento descrive i dati del progetto in due livelli:

- il **modello completo** della catena (diagramma qui sotto), che è il traguardo dell'esercizio della guida D;
- lo **schema realmente in uso** nel database del progetto, più piccolo, riportato nella sezione «Cosa c'è oggi nel database».

Il diagramma è testo [Mermaid](https://mermaid.js.org/syntax/entityRelationshipDiagram.html): GitHub lo disegna direttamente.
Serve anche all'agente AI della guida F, che lo riceverà come descrizione dello schema.

## Diagramma

```mermaid
erDiagram
    CATEGORY ||--o{ PRODUCT : classifica
    SUPPLIER |o--o{ PRODUCT : fornisce
    STORE ||--o{ EMPLOYEE : impiega
    STORE ||--o{ STOCK : tiene
    PRODUCT ||--o{ STOCK : "è in giacenza"
    STORE ||--o{ SALE : registra
    PRODUCT ||--o{ SALE : "è venduto"
    PROMOTION ||--o{ PRODUCT_PROMOTION : include
    PRODUCT ||--o{ PRODUCT_PROMOTION : "è in promozione"

    CATEGORY {
        smallint category_id PK
        varchar name UK
    }
    SUPPLIER {
        int supplier_id PK
        varchar name
        char vat_number UK
        varchar email
    }
    PRODUCT {
        varchar sku PK
        varchar name
        smallint category_id FK
        int supplier_id FK "opzionale"
        numeric list_price
        numeric unit_cost
    }
    STORE {
        varchar store_id PK
        varchar name
        varchar city
        numeric sqm
        date opened_on
    }
    EMPLOYEE {
        int employee_id PK
        varchar store_id FK
        varchar full_name
        varchar role "store_manager, sales_assistant, cashier"
        date hired_on
    }
    STOCK {
        varchar store_id PK, FK
        varchar sku PK, FK
        int quantity
    }
    PROMOTION {
        int promotion_id PK
        varchar name
        numeric discount_pct
        date valid_from
        date valid_to
    }
    PRODUCT_PROMOTION {
        int promotion_id PK, FK
        varchar sku PK, FK
    }
    SALE {
        bigint sale_id PK
        varchar store_id FK
        varchar sku FK
        date sale_date
        int quantity
        numeric unit_price
    }
```

Notazione a zampa di gallina: `||` esattamente uno, `|o` zero o uno, `o{` zero o più.
La relazione N:M tra promozioni e prodotti è risolta dalla tabella ponte `PRODUCT_PROMOTION`.

## Decisioni di modellazione

| Tema | Scelta | Perché |
|---|---|---|
| Chiave di `stores` e `products` | **Naturale**: `store_id` («S1») e `sku` («FE-01») | Sono codici stabili, già usati dal CSV, dalle analisi e dai negozi stessi. Un join o un messaggio d'errore mostra «FE-01», non un numero opaco. Il costo: se un codice cambiasse, andrebbe aggiornato ovunque; per questo i codici non si riusano né si modificano. |
| Chiave di `sales`, `employees`, `categories`, `suppliers`, `promotions` | **Surrogata**: `GENERATED ALWAYS AS IDENTITY` | Una vendita non ha un identificatore naturale (lo stesso prodotto può essere venduto due volte nello stesso negozio nello stesso giorno). `ALWAYS` impedisce di inserire a mano un numero che collida con la sequenza. |
| Chiave di `stock` | **Composta**: `(store_id, sku)` | Esiste una sola giacenza per coppia negozio-prodotto: la coppia *è* l'identità. Una chiave surrogata aggiuntiva permetterebbe righe duplicate per la stessa coppia. |
| Chiave di `product_promotions` | **Composta**: `(promotion_id, sku)` | Stesso motivo: impedisce di associare due volte lo stesso prodotto alla stessa promozione. |
| `category` come tabella | Tabella `categories` invece di una colonna di testo su `products` | Una categoria scritta in dodici modi diversi («Maglieria», «maglieria », «magl.») rompe ogni `GROUP BY`. Con la tabella il nome è scritto una volta e il vincolo `NOT NULL` + chiave esterna garantisce che ogni prodotto ne abbia una valida. |
| Un solo responsabile per negozio | Indice univoco **parziale** `ux_one_manager_per_store ON employees (store_id) WHERE role = 'store_manager'` | Un vincolo `UNIQUE` normale impedirebbe di avere più dipendenti nello stesso negozio. L'indice parziale applica l'unicità solo alle righe con ruolo di responsabile. |
| Costo non superiore al prezzo | `CHECK (unit_cost <= list_price)` su `products` | Un margine negativo sul listino è quasi sempre un errore di inserimento; meglio che il database lo rifiuti. Non vale per `sales.unit_price`, che può scendere sotto il costo con una promozione. |
| `unit_price` in `sales` | Colonna propria, **non** derivata dal listino | Il prezzo effettivo è un fatto storico: se domani il listino cambia, le vendite di ieri non devono cambiare. È una duplicazione voluta, non una denormalizzazione per comodità. |
| Importi | `NUMERIC(10,2)`, mai `FLOAT` | I tipi in virgola mobile non rappresentano esattamente 0,10: le somme di molte righe accumulano errori. Lato Java corrisponde a `BigDecimal`. |
| Fornitore opzionale | `supplier_id` ammette `NULL` | «Di solito» un prodotto ha un fornitore: non tutti (per esempio i prodotti a marchio proprio). La relazione è `|o--o{`. |
| Promozioni | Percentuale in `NUMERIC(4,1)` con `CHECK (discount_pct > 0 AND discount_pct < 100)` e `CHECK (valid_to >= valid_from)` | Uno sconto del 100% o negativo, o un periodo che finisce prima di cominciare, sono dati impossibili e vanno rifiutati alla porta. |
| Cancellazioni | `ON DELETE CASCADE` solo su `product_promotions → promotions` | Eliminando una promozione devono sparire i suoi collegamenti, non i prodotti. Per tutte le altre relazioni la cancellazione di un padre con figli è **vietata** (comportamento predefinito): una vendita non deve mai restare orfana. |

## Cosa c'è oggi nel database

Il progetto non applica tutto il modello: ogni passo aggiunge solo ciò che serve.

| Tabella | Schema v1 (`db/init`) | Schema v2 (`db/migrations/V2__categories.sql`) |
|---|---|---|
| `stores` | sì | invariata |
| `products` | sì, con la categoria come testo | `category` sostituita da `category_id` e vincolo `ck_cost_le_price` |
| `categories` | no | **nuova** |
| `sales` | sì | invariata |
| vista `v_sales_enriched` | no | **nuova**: vendite unite a negozio, prodotto e categoria, con `revenue` e `margin` già calcolati |
| `suppliers`, `employees`, `stock`, `promotions`, `product_promotions` | no | no |

Il modello completo si può eseguire, su un database vuoto, con [`db/reference/schema_full.sql`](../db/reference/schema_full.sql).
Il file contiene in fondo tre inserimenti che devono fallire (secondo responsabile nello stesso negozio, costo superiore al prezzo, vendita con SKU inesistente): provarli è il modo più rapido per vedere i vincoli lavorare.

## Verifiche

- Schema completo eseguito senza errori su PostgreSQL 16, database vuoto; le tre violazioni producono rispettivamente `duplicate key value violates unique constraint "ux_one_manager_per_store"`, `violates check constraint` e `violates foreign key constraint`.
- Migrazione V2 eseguita sul database con 5.019 vendite: fatturato totale invariato (866.593,63 €) prima e dopo.
