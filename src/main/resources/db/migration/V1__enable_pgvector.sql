-- Habilita la extensión pgvector (tipo "vector" y operadores de distancia).
-- La tabla de fragmentos se crea en la fase 2, cuando se conozcan los metadatos.
CREATE EXTENSION IF NOT EXISTS vector;
