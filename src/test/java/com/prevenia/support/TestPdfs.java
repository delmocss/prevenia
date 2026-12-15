package com.prevenia.support;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;

/**
 * Genera PDF de prueba con PDFBox, para no guardar ficheros binarios (ni de terceros) en el repositorio.
 */
public final class TestPdfs {

    private TestPdfs() {
    }

    /** Un PDF con una página por cada texto; {@code title} puede ser null (PDF sin título). */
    public static Path create(Path file, String title, String... pageTexts) throws IOException {
        return create(file, title, List.of(), pageTexts);
    }

    /**
     * Como {@link #create(Path, String, String...)}, pero con marcadores.
     *
     * @param bookmarks pares "título@página" (página desde 1), por ejemplo {@code "Introducción@1"}
     */
    public static Path create(Path file, String title, List<String> bookmarks, String... pageTexts)
            throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String text : pageTexts) {
                PDPage page = new PDPage();
                document.addPage(page);
                if (text.isBlank()) {
                    continue; // página en blanco, sin texto
                }
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(font, 11);
                    content.setLeading(14);
                    content.newLineAtOffset(50, 700);
                    for (String line : wrap(text, 80)) {
                        content.showText(line);
                        content.newLine();
                    }
                    content.endText();
                }
            }
            if (title != null) {
                document.getDocumentInformation().setTitle(title);
            }
            if (!bookmarks.isEmpty()) {
                PDDocumentOutline outline = new PDDocumentOutline();
                document.getDocumentCatalog().setDocumentOutline(outline);
                for (String bookmark : bookmarks) {
                    int at = bookmark.lastIndexOf('@');
                    PDOutlineItem item = new PDOutlineItem();
                    item.setTitle(bookmark.substring(0, at));
                    PDPageFitDestination destination = new PDPageFitDestination();
                    destination.setPage(document.getPage(Integer.parseInt(bookmark.substring(at + 1)) - 1));
                    item.setDestination(destination);
                    outline.addLast(item);
                }
            }
            document.save(file.toFile());
        }
        return file;
    }

    private static List<String> wrap(String text, int width) {
        List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }
}
