-- Migrazione V3: un utente del database di SOLA LETTURA per l'agente.
-- L'agente sceglie da solo gli strumenti da chiamare: i permessi del database sono l'ultima difesa se qualcosa va storto
-- (un bug negli strumenti, un'istruzione ostile nascosta in un testo). Con questo utente, anche nel caso peggiore,
-- l'agente può leggere la vista dei dati di vendita ma non modificarli, cancellarli né leggere altre tabelle.
--
-- Da eseguire UNA volta, con l'utente proprietario del database:
--   bash:       docker compose exec -T db psql -U retail -d retail -v ON_ERROR_STOP=1 < db/migrations/V3__agent_readonly.sql
--   PowerShell: Get-Content db\migrations\V3__agent_readonly.sql | docker exec -i retail-db psql -U retail -d retail -v ON_ERROR_STOP=1
--               (container retail-db della guida D; con Docker Compose il servizio si chiama db: docker compose exec -T db psql ...)
-- La password è di sviluppo, come retail_dev: in un ambiente vero va cambiata e passata con AGENT_DB_PASSWORD.
BEGIN;

-- idempotente: se l'utente esiste già (altra copia del database sullo stesso server) non fallisce e non ne cambia la password
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'agent_ro') THEN
        CREATE ROLE agent_ro LOGIN PASSWORD 'agent_ro_dev' NOSUPERUSER NOCREATEDB NOCREATEROLE;
    END IF;
END
$$;

DO $$
BEGIN
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO agent_ro', current_database());
END
$$;
GRANT USAGE ON SCHEMA public TO agent_ro;

-- Privilegio minimo: SOLO la vista che le query dell'agente leggono. In PostgreSQL i permessi sulle tabelle sotto una vista
-- si controllano sul PROPRIETARIO della vista, quindi agent_ro non ha bisogno di leggere sales, stores o products:
-- non può vedere né toccare nient'altro (nemmeno agent_memory, qualunque sia l'ordine con cui si applicano le migrazioni).
GRANT SELECT ON v_sales_enriched TO agent_ro;
COMMIT;
