package com.prevenia.ingestion;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * Extrae el texto de un PDF página a página con PDFBox.
 * <p>
 * Se usa el extractor básico ({@link PDFTextStripper}), que sigue el orden en que el PDF dibuja el texto.
 * En las guías del INSST, que van a dos columnas, eso da un orden de lectura correcto. Se descartó el lector
 * de Spring AI porque reconstruye la posición visual de cada línea y mezcla las dos columnas (D-011).
 */
final class PdfPageExtractor {

    /** Texto de una página. {@code number} empieza en 1. */
    record Page(int number, String text) {
    }

    private PdfPageExtractor() {
    }

    static List<Page> extract(Path pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setLineSeparator("\n");
            stripper.setParagraphEnd("\n\n"); // línea en blanco donde PDFBox detecta el final de un párrafo
            List<Page> pages = new ArrayList<>();
            for (int number = 1; number <= document.getNumberOfPages(); number++) {
                stripper.setStartPage(number);
                stripper.setEndPage(number);
                pages.add(new Page(number, clean(stripper.getText(document))));
            }
            return pages;
        }
    }

    /**
     * Limpia artefactos típicos de los PDF: guiones opcionales y palabras partidas a final de línea
     * ("pasi-\nllos" pasa a "pasillos").
     */
    static String clean(String raw) {
        return raw
                .replace("­", "")
                .replaceAll("(\\p{L})-[ \\t]*\\n[ \\t]*(\\p{Ll})", "$1$2");
    }
}
