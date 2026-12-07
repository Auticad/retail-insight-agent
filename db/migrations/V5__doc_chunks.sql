-- Migrazione V5: i frammenti dei documenti aziendali e i loro vettori (RAG con pgvector).
-- Richiede un PostgreSQL con l'estensione pgvector: l'immagine pgvector/pgvector:pg16 (la usa docker-compose.yml) la contiene,
-- l'immagine postgres:16 no. Da eseguire UNA volta, dopo V3 (serve il ruolo agent_ro), con l'utente proprietario:
--   bash:       docker compose exec -T db psql -U retail -d retail -v ON_ERROR_STOP=1 < db/migrations/V5__doc_chunks.sql
--   PowerShell: Get-Content db\migrations\V5__doc_chunks.sql | docker exec -i retail-db psql -U retail -d retail -v ON_ERROR_STOP=1
-- Prima di eseguirla si può controllare che l'estensione sia disponibile:
--   docker exec retail-db psql -U retail -d retail -c "SELECT name, default_version FROM pg_available_extensions WHERE name = 'vector'"
-- La colonna ha 768 dimensioni, quelle di nomic-embed-text: con un altro modello di embedding il numero cambia
-- (e vanno rifatti tutti i vettori).
BEGIN;

CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE doc_chunks (
    id              BIGSERIAL PRIMARY KEY,
    source          VARCHAR(200) NOT NULL,
    chunk_index     INTEGER      NOT NULL,
    title           VARCHAR(200) NOT NULL,
    content         TEXT         NOT NULL,
    embedding_model VARCHAR(100) NOT NULL,
    embedding       vector(768)  NOT NULL,
    indexed_at      TIMESTAMP    NOT NULL DEFAULT now(),
    UNIQUE (source, chunk_index)
);

-- indice approssimato (HNSW) per la distanza coseno: con poche centinaia di frammenti non serve,
-- con centinaia di migliaia evita di confrontare la domanda con ogni vettore
CREATE INDEX doc_chunks_embedding_idx ON doc_chunks USING hnsw (embedding vector_cosine_ops);

-- l'agente cerca con agent_ro: può leggere i frammenti, non scriverli. L'indicizzazione la fa il proprietario.
GRANT SELECT ON doc_chunks TO agent_ro;

COMMIT;
