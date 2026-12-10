package com.prevenia.ingestion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Ingesta todos los PDF de {@code prevenia.ingestion.guides-dir} y termina.
 * Solo se activa con el perfil "ingest":
 * {@code mvn spring-boot:run -Dspring-boot.run.profiles=local,ingest}.
 * <p>
 * Un PDF que falla no impide ingerir los demás, pero el proceso acaba con error para que se note.
 */
@Component
@Profile("ingest")
public class IngestionRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(IngestionRunner.class);

    private final PdfIngestionService ingestionService;
    private final IngestionProperties properties;

    public IngestionRunner(PdfIngestionService ingestionService, IngestionProperties properties) {
        this.ingestionService = ingestionService;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        Path dir = properties.guidesDir();
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("No existe la carpeta de guías: " + dir.toAbsolutePath());
        }

        List<Path> pdfs;
        try (Stream<Path> files = Files.list(dir)) {
            pdfs = files.filter(IngestionRunner::isPdf).sorted().toList();
        }
        if (pdfs.isEmpty()) {
            log.warn("No hay PDF en {}", dir.toAbsolutePath());
            return;
        }

        int failures = 0;
        for (Path pdf : pdfs) {
            try {
                ingestionService.ingest(pdf);
            } catch (Exception e) {
                failures++;
                log.error("{}: falló la ingesta: {}", pdf.getFileName(), e.getMessage(), e);
            }
        }
        log.info("Ingesta terminada: {} documento(s), {} con error", pdfs.size(), failures);
        if (failures > 0) {
            throw new IllegalStateException(failures + " documento(s) no se pudieron ingerir");
        }
    }

    private static boolean isPdf(Path path) {
        return Files.isRegularFile(path)
                && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf");
    }
}
