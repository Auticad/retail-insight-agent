-- Migrazione V4: memoria a lungo termine dell'agente (preferenze e fatti stabili per utente).
-- Da eseguire UNA volta, con l'utente proprietario del database (retail), non con agent_ro:
--   bash:       docker compose exec -T db psql -U retail -d retail -v ON_ERROR_STOP=1 < db/migrations/V4__agent_memory.sql
--   PowerShell: Get-Content db\migrations\V4__agent_memory.sql | docker exec -i retail-db psql -U retail -d retail -v ON_ERROR_STOP=1
--               (container retail-db della guida D; con Docker Compose il servizio si chiama db: docker compose exec -T db psql ...)
-- La tabella contiene dati su persone: ha una scadenza (expires_at) e va cancellabile per utente (JdbcMemoryStore.forget).
-- agent_ro non ha alcun permesso su questa tabella: l'agente scrive la memoria solo attraverso gli strumenti remember e recall,
-- che usano la connessione normale con lo user_id fissato dal codice.
BEGIN;

CREATE TABLE agent_memory (
    user_id    VARCHAR(50)  NOT NULL,
    mem_key    VARCHAR(100) NOT NULL,
    mem_value  TEXT         NOT NULL,
    updated_at TIMESTAMP    NOT NULL DEFAULT now(),
    expires_at TIMESTAMP,
    PRIMARY KEY (user_id, mem_key)
);

COMMIT;
