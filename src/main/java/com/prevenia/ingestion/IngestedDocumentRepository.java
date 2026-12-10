package com.prevenia.ingestion;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Registro de los PDF ya ingeridos (tabla {@code ingested_document}). */
@Repository
public class IngestedDocumentRepository {

    /** Con qué contenido (hash) y qué configuración se ingirió un documento. */
    public record State(String sha256, String settings) {
    }

    private final JdbcClient jdbc;

    public IngestedDocumentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<State> findState(String filename) {
        return jdbc.sql("SELECT sha256, settings FROM ingested_document WHERE filename = :filename")
                .param("filename", filename)
                .query((rs, rowNum) -> new State(rs.getString("sha256"), rs.getString("settings")))
                .optional();
    }

    public void upsert(String filename, String sha256, String settings, String title, int chunkCount) {
        jdbc.sql("""
                        INSERT INTO ingested_document (filename, sha256, settings, title, chunk_count, ingested_at)
                        VALUES (:filename, :sha256, :settings, :title, :chunkCount, now())
                        ON CONFLICT (filename) DO UPDATE
                           SET sha256 = :sha256, settings = :settings, title = :title,
                               chunk_count = :chunkCount, ingested_at = now()
                        """)
                .param("filename", filename)
                .param("sha256", sha256)
                .param("settings", settings)
                .param("title", title)
                .param("chunkCount", chunkCount)
                .update();
    }
}
