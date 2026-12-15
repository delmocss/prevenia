package com.prevenia.ingestion;

import com.prevenia.ingestion.IngestionResult.Status;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ingesta un PDF: lo lee por páginas, lo trocea y guarda los fragmentos con sus metadatos.
 * <p>
 * Es idempotente. Decide qué hacer con el SHA-256 del fichero y la huella de la configuración
 * (versión del extractor, tamaño de fragmento y solapamiento):
 * <ul>
 *   <li>nombre desconocido: se ingesta ({@link Status#INGESTED});</li>
 *   <li>mismo nombre, mismo hash y misma configuración: no se toca nada ({@link Status#UNCHANGED});</li>
 *   <li>mismo nombre pero hash o configuración distintos: se borran sus fragmentos viejos y se insertan
 *       los nuevos ({@link Status#UPDATED}).</li>
 * </ul>
 * La huella de la configuración evita un fallo silencioso: si cambias el tamaño de fragmento y el PDF es
 * el mismo, sin ella los datos viejos se quedarían como válidos.
 * Todo ocurre en una sola transacción: si algo falla (por ejemplo, el modelo de embeddings no responde),
 * la base de datos queda como estaba, sin fragmentos a medias.
 */
@Service
public class PdfIngestionService {

    private static final Logger log = LoggerFactory.getLogger(PdfIngestionService.class);

    /** Subir al cambiar la forma de extraer o limpiar el texto: fuerza a reingestar todo. */
    static final String EXTRACTOR_VERSION = "pdfbox-text-1";

    private final VectorStore vectorStore;
    private final IngestedDocumentRepository documents;
    private final IngestionProperties properties;

    public PdfIngestionService(VectorStore vectorStore, IngestedDocumentRepository documents,
                               IngestionProperties properties) {
        this.vectorStore = vectorStore;
        this.documents = documents;
        this.properties = properties;
    }

    @Transactional
    public IngestionResult ingest(Path pdf) throws IOException {
        String filename = pdf.getFileName().toString();
        String sha256 = Sha256.of(pdf);
        String settings = settingsFingerprint();
        Optional<IngestedDocumentRepository.State> previous = documents.findState(filename);

        if (previous.isPresent() && previous.get().equals(new IngestedDocumentRepository.State(sha256, settings))) {
            log.info("{}: sin cambios, no se reingesta", filename);
            return new IngestionResult(filename, Status.UNCHANGED, 0);
        }

        List<Document> chunks = buildChunks(pdf, filename, sha256);
        if (chunks.isEmpty()) {
            throw new IllegalStateException("El PDF no tiene texto extraíble (¿está escaneado?): " + filename);
        }

        if (previous.isPresent()) {
            vectorStore.delete(new FilterExpressionBuilder().eq(ChunkMetadata.DOCUMENT, filename).build());
        }
        vectorStore.add(chunks);
        documents.upsert(filename, sha256, settings, titleOf(chunks), chunks.size());

        Status status = previous.isPresent() ? Status.UPDATED : Status.INGESTED;
        log.info("{}: {} ({} fragmentos)", filename, status, chunks.size());
        return new IngestionResult(filename, status, chunks.size());
    }

    private List<Document> buildChunks(Path pdf, String filename, String sha256) throws IOException {
        String title = readTitle(pdf).orElseGet(() -> withoutExtension(filename));
        PdfSectionResolver sections = PdfSectionResolver.from(pdf);
        ChunkSplitter splitter = new ChunkSplitter(properties.chunkSize(), properties.chunkOverlap());

        // Se trocea página a página: así cada fragmento pertenece a una única página.
        List<Document> chunks = new ArrayList<>();
        for (PdfPageExtractor.Page page : PdfPageExtractor.extract(pdf)) {
            int pageNumber = page.number();
            List<String> parts = splitter.split(page.text());
            for (int i = 0; i < parts.size(); i++) {
                Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put(ChunkMetadata.DOCUMENT, filename);
                metadata.put(ChunkMetadata.TITLE, title);
                metadata.put(ChunkMetadata.PAGE, pageNumber);
                sections.sectionFor(pageNumber).ifPresent(s -> metadata.put(ChunkMetadata.SECTION, s));
                // Id determinista: el mismo contenido siempre produce el mismo id.
                String id = UUID.nameUUIDFromBytes((sha256 + ":" + pageNumber + ":" + i)
                        .getBytes(StandardCharsets.UTF_8)).toString();
                chunks.add(new Document(id, parts.get(i), metadata));
            }
        }
        return chunks;
    }

    private String settingsFingerprint() {
        return "extractor=%s;chunkSize=%d;chunkOverlap=%d".formatted(
                EXTRACTOR_VERSION, properties.chunkSize(), properties.chunkOverlap());
    }

    private static String titleOf(List<Document> chunks) {
        return (String) chunks.get(0).getMetadata().get(ChunkMetadata.TITLE);
    }

    private static Optional<String> readTitle(Path pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            String title = document.getDocumentInformation().getTitle();
            return Optional.ofNullable(title).map(String::strip).filter(t -> !t.isEmpty());
        }
    }

    private static String withoutExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }
}
