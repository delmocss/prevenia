-- Fragmentos de las guías con su embedding. Es la tabla que espera PgVectorStore de Spring AI
-- (id, content, metadata, embedding), pero la crea Flyway para controlar tipos e índices.
-- Los metadatos son jsonb: documento, título, página y (si existe) sección.
CREATE TABLE vector_store (
    id        uuid PRIMARY KEY,
    content   text   NOT NULL,
    metadata  jsonb  NOT NULL,
    embedding vector(1024) NOT NULL   -- bge-m3 produce 1024 dimensiones
);

-- Índice HNSW con distancia coseno: búsqueda aproximada de vecinos sin recorrer toda la tabla.
CREATE INDEX vector_store_embedding_hnsw
    ON vector_store USING hnsw (embedding vector_cosine_ops);

-- Para borrar rápido todos los fragmentos de un documento cuando cambia su PDF.
CREATE INDEX vector_store_document_idx
    ON vector_store ((metadata ->> 'document'));

-- Un registro por PDF ingerido. El hash SHA-256 decide si hay que reingestar.
CREATE TABLE ingested_document (
    filename    text PRIMARY KEY,
    sha256      char(64)    NOT NULL,
    -- Huella de la configuración de ingesta (extractor, tamaño de fragmento, solapamiento).
    -- Si cambia, hay que reingestar aunque el PDF sea el mismo.
    settings    text        NOT NULL,
    title       text        NOT NULL,
    chunk_count integer     NOT NULL,
    ingested_at timestamptz NOT NULL DEFAULT now()
);
