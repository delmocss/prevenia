package com.prevenia.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.prevenia.ingestion.IngestionResult.Status;
import com.prevenia.support.AbstractPostgresIT;
import com.prevenia.support.FakeEmbeddingModel;
import com.prevenia.support.TestPdfs;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class PdfIngestionIT extends AbstractPostgresIT {

    @Autowired
    private PdfIngestionService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private FakeEmbeddingModel embeddings;

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private IngestedDocumentRepository documents;

    @TempDir
    Path dir;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("TRUNCATE vector_store, ingested_document");
        embeddings.failing(false);
    }

    @Test
    void ingestingTheSamePdfTwiceDoesNotDuplicateAnything() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("guia.pdf"), "Guía de prueba",
                "Primera página sobre carretillas.", "Segunda página sobre estanterías.", "Tercera página sobre cargas.");

        IngestionResult first = service.ingest(pdf);
        long chunksAfterFirst = countChunks();
        IngestionResult second = service.ingest(pdf);

        assertThat(first.status()).isEqualTo(Status.INGESTED);
        assertThat(first.chunks()).isEqualTo(3);
        assertThat(second.status()).isEqualTo(Status.UNCHANGED);
        assertThat(countChunks()).isEqualTo(chunksAfterFirst).isEqualTo(3);
        assertThat(countDocuments()).isEqualTo(1);
    }

    @Test
    void aChangedPdfReplacesItsOldChunks() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("guia.pdf"), "Guía",
                "Texto antiguo uno.", "Texto antiguo dos.", "Texto antiguo tres.");
        service.ingest(pdf);
        String oldHash = jdbc.queryForObject("SELECT sha256 FROM ingested_document", String.class);

        TestPdfs.create(pdf, "Guía", "Texto nuevo uno.", "Texto nuevo dos.");
        IngestionResult result = service.ingest(pdf);

        assertThat(result.status()).isEqualTo(Status.UPDATED);
        assertThat(countChunks()).isEqualTo(2);
        assertThat(countChunksContaining("antiguo")).isZero();
        assertThat(countChunksContaining("nuevo")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT sha256 FROM ingested_document", String.class)).isNotEqualTo(oldHash);
        assertThat(jdbc.queryForObject("SELECT chunk_count FROM ingested_document", Integer.class)).isEqualTo(2);
    }

    @Test
    void changingTheChunkSettingsReingestsEvenWhenThePdfIsTheSame() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("guia.pdf"), "Guía",
                "La carretilla debe circular con la carga baja y el mástil inclinado. ".repeat(30));
        service.ingest(pdf);
        long chunksWithBigChunks = countChunks();

        PdfIngestionService smallChunks = new PdfIngestionService(vectorStore, documents,
                new IngestionProperties(dir, 200, 20));
        IngestionResult result = smallChunks.ingest(pdf);

        assertThat(result.status()).isEqualTo(Status.UPDATED);
        assertThat(countChunks()).isGreaterThan(chunksWithBigChunks).isEqualTo(result.chunks());
        assertThat(jdbc.queryForObject("SELECT settings FROM ingested_document", String.class))
                .contains("chunkSize=200").contains("chunkOverlap=20");
        // y con la misma configuración otra vez, ya no hace nada
        assertThat(smallChunks.ingest(pdf).status()).isEqualTo(Status.UNCHANGED);
    }

    @Test
    void ingestingOneDocumentDoesNotTouchAnother() throws Exception {
        Path a = TestPdfs.create(dir.resolve("a.pdf"), "A", "Contenido de A.");
        Path b = TestPdfs.create(dir.resolve("b.pdf"), "B", "Contenido de B uno.", "Contenido de B dos.");
        service.ingest(a);
        service.ingest(b);

        TestPdfs.create(b, "B", "B reescrito.");
        service.ingest(b);

        assertThat(countChunksOf("a.pdf")).isEqualTo(1);
        assertThat(countChunksOf("b.pdf")).isEqualTo(1);
        assertThat(countDocuments()).isEqualTo(2);
    }

    @Test
    void chunksCarryDocumentTitleAndPageMetadata() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("guia.pdf"), "Guía de prueba",
                "Alfa en la primera.", "Bravo en la segunda.", "Charlie en la tercera.");

        service.ingest(pdf);

        Map<String, Object> bravo = jdbc.queryForMap(
                "SELECT metadata ->> 'document' AS document, metadata ->> 'title' AS title, "
                        + "(metadata ->> 'page')::int AS page FROM vector_store WHERE content LIKE '%Bravo%'");
        assertThat(bravo).containsEntry("document", "guia.pdf")
                .containsEntry("title", "Guía de prueba")
                .containsEntry("page", 2);
    }

    @Test
    void aPdfWithoutTitleFallsBackToTheFilename() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("sin-titulo.pdf"), null, "Algún texto.");

        service.ingest(pdf);

        assertThat(jdbc.queryForObject("SELECT title FROM ingested_document", String.class)).isEqualTo("sin-titulo");
        assertThat(jdbc.queryForObject("SELECT metadata ->> 'title' FROM vector_store", String.class))
                .isEqualTo("sin-titulo");
    }

    @Test
    void sectionComesFromThePdfBookmarksWhenTheyExist() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("con-indice.pdf"), "Con índice",
                List.of("Introducción@1", "Riesgos@3"),
                "Texto uno.", "Texto dos.", "Texto tres.");

        service.ingest(pdf);

        assertThat(sectionOfPage(1)).isEqualTo("Introducción");
        assertThat(sectionOfPage(2)).isEqualTo("Introducción");
        assertThat(sectionOfPage(3)).isEqualTo("Riesgos");
    }

    @Test
    void thereIsNoSectionKeyWhenThePdfHasNoBookmarks() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("sin-indice.pdf"), "Sin índice", "Texto uno.");

        service.ingest(pdf);

        Boolean hasSection = jdbc.queryForObject("SELECT metadata ? 'section' FROM vector_store", Boolean.class);
        assertThat(hasSection).isFalse();
    }

    @Test
    void aPdfWithoutExtractableTextIsRejectedAndNothingIsStored() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("vacio.pdf"), "Vacío", " ", " ");

        assertThatThrownBy(() -> service.ingest(pdf))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("vacio.pdf");

        assertThat(countChunks()).isZero();
        assertThat(countDocuments()).isZero();
    }

    @Test
    void aFailedUpdateLeavesThePreviousVersionIntact() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("guia.pdf"), "Guía", "Versión original uno.", "Versión original dos.");
        service.ingest(pdf);
        String hash = jdbc.queryForObject("SELECT sha256 FROM ingested_document", String.class);

        TestPdfs.create(pdf, "Guía", "Versión nueva.");
        embeddings.failing(true); // el modelo de embeddings cae justo al reingestar
        assertThatThrownBy(() -> service.ingest(pdf)).isInstanceOf(RuntimeException.class);

        // La transacción hizo rollback: ni se borró lo viejo ni quedó nada a medias.
        assertThat(countChunks()).isEqualTo(2);
        assertThat(countChunksContaining("original")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT sha256 FROM ingested_document", String.class)).isEqualTo(hash);
    }

    private long countChunks() {
        return jdbc.queryForObject("SELECT count(*) FROM vector_store", Long.class);
    }

    private long countDocuments() {
        return jdbc.queryForObject("SELECT count(*) FROM ingested_document", Long.class);
    }

    private long countChunksContaining(String text) {
        return jdbc.queryForObject("SELECT count(*) FROM vector_store WHERE content LIKE ?", Long.class,
                "%" + text + "%");
    }

    private long countChunksOf(String filename) {
        return jdbc.queryForObject("SELECT count(*) FROM vector_store WHERE metadata ->> 'document' = ?",
                Long.class, filename);
    }

    private String sectionOfPage(int page) {
        return jdbc.queryForObject("SELECT metadata ->> 'section' FROM vector_store WHERE (metadata ->> 'page')::int = ?",
                String.class, page);
    }
}
