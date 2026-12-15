package com.prevenia.ingestion;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;

/**
 * Averigua la sección de cada página a partir de los marcadores (el índice lateral) del PDF.
 * <p>
 * Es de mejor esfuerzo: si el PDF no trae marcadores, no hay sección y {@link #sectionFor} devuelve vacío.
 * Para una página se elige el último marcador que empieza en esa página o antes, según el orden del documento.
 */
public final class PdfSectionResolver {

    private record Entry(int page, String title) {
    }

    private final List<Entry> entries;

    private PdfSectionResolver(List<Entry> entries) {
        this.entries = entries;
    }

    public static PdfSectionResolver from(Path pdf) throws IOException {
        List<Entry> entries = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            PDDocumentOutline outline = document.getDocumentCatalog().getDocumentOutline();
            if (outline != null) {
                collect(outline, document, entries);
            }
        }
        return new PdfSectionResolver(entries);
    }

    private static void collect(PDOutlineNode node, PDDocument document, List<Entry> entries) throws IOException {
        for (PDOutlineItem item = node.getFirstChild(); item != null; item = item.getNextSibling()) {
            PDPage page = item.findDestinationPage(document);
            String title = item.getTitle() == null ? "" : item.getTitle().replaceAll("\\s+", " ").strip();
            if (page != null && !title.isEmpty()) {
                entries.add(new Entry(document.getPages().indexOf(page) + 1, title));
            }
            collect(item, document, entries);
        }
    }

    /** @param page número de página, empezando en 1 */
    public Optional<String> sectionFor(int page) {
        String found = null;
        for (Entry entry : entries) {
            if (entry.page() <= page) {
                found = entry.title();
            }
        }
        return Optional.ofNullable(found);
    }
}
