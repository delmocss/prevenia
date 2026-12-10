package com.prevenia.ingestion;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Trocea el texto de UNA página en fragmentos de como máximo {@code maxChars} caracteres.
 * <p>
 * Estrategia: se respetan, por este orden, los límites de párrafo, de frase y de palabra.
 * Cada fragmento nuevo arranca con las últimas {@code overlap} caracteres del anterior
 * (solapamiento), para que una idea que cae justo en la frontera aparezca entera en alguno.
 * <p>
 * El splitter no conoce las páginas: quien lo llama le pasa una página cada vez, y así
 * ningún fragmento cruza de página y la cita "[documento, p. N]" es exacta.
 */
public final class ChunkSplitter {

    private static final Pattern BLANK_LINE = Pattern.compile("\\n\\s*\\n");
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?;:])\\s+");

    private final int maxChars;
    private final int overlap;

    public ChunkSplitter(int maxChars, int overlap) {
        if (maxChars <= 0) {
            throw new IllegalArgumentException("maxChars debe ser positivo");
        }
        if (overlap < 0 || overlap >= maxChars) {
            throw new IllegalArgumentException("overlap debe estar entre 0 y maxChars - 1");
        }
        this.maxChars = maxChars;
        this.overlap = overlap;
    }

    public List<String> split(String text) {
        List<String> units = toUnits(text);
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean hasNewContent = false; // false si "current" solo contiene el solapamiento heredado

        for (String unit : units) {
            if (current.length() > 0 && current.length() + 1 + unit.length() > maxChars) {
                if (hasNewContent) {
                    chunks.add(current.toString());
                }
                String tail = hasNewContent ? overlapTail(current.toString()) : "";
                current = new StringBuilder(tail);
                hasNewContent = false;
                if (current.length() > 0 && current.length() + 1 + unit.length() > maxChars) {
                    current.setLength(0); // el solapamiento no cabe junto a esta unidad: se descarta
                }
            }
            if (current.length() > 0) {
                current.append(' ');
            }
            current.append(unit);
            hasNewContent = true;
        }
        if (hasNewContent) {
            chunks.add(current.toString());
        }
        return chunks;
    }

    /** Divide el texto en unidades que ya caben en un fragmento: párrafos, o frases, o palabras. */
    private List<String> toUnits(String text) {
        List<String> units = new ArrayList<>();
        if (text == null) {
            return units;
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').replace(' ', ' ');
        for (String paragraph : BLANK_LINE.split(normalized)) {
            String clean = collapseWhitespace(paragraph);
            if (clean.isEmpty()) {
                continue;
            }
            if (clean.length() <= maxChars) {
                units.add(clean);
                continue;
            }
            for (String sentence : SENTENCE_END.split(clean)) {
                if (sentence.length() <= maxChars) {
                    units.add(sentence);
                } else {
                    units.addAll(splitByWords(sentence));
                }
            }
        }
        return units;
    }

    /**
     * Parte una frase demasiado larga en piezas de {@code maxChars - overlap - 1} como máximo
     * (o de {@code maxChars} si no hay solapamiento).
     * Son más cortas que un fragmento a propósito: así, al empezar el siguiente fragmento con el
     * solapamiento, todavía queda hueco para la pieza (si no, el solapamiento se descartaría).
     */
    private List<String> splitByWords(String sentence) {
        int limit = overlap == 0 ? maxChars : Math.max(1, maxChars - overlap - 1);
        List<String> pieces = new ArrayList<>();
        StringBuilder piece = new StringBuilder();
        for (String word : sentence.split(" ")) {
            while (word.length() > limit) { // palabra más larga que el fragmento: corte duro
                if (piece.length() > 0) {
                    pieces.add(piece.toString());
                    piece.setLength(0);
                }
                pieces.add(word.substring(0, limit));
                word = word.substring(limit);
            }
            if (piece.length() > 0 && piece.length() + 1 + word.length() > limit) {
                pieces.add(piece.toString());
                piece.setLength(0);
            }
            if (piece.length() > 0) {
                piece.append(' ');
            }
            piece.append(word);
        }
        if (piece.length() > 0) {
            pieces.add(piece.toString());
        }
        return pieces;
    }

    /** Últimas {@code overlap} caracteres del fragmento, empezando en un límite de palabra. */
    private String overlapTail(String chunk) {
        if (overlap == 0) {
            return "";
        }
        if (chunk.length() <= overlap) {
            return chunk;
        }
        int start = chunk.length() - overlap;
        if (!Character.isWhitespace(chunk.charAt(start - 1))) {
            int nextSpace = chunk.indexOf(' ', start);
            if (nextSpace < 0) {
                return "";
            }
            start = nextSpace + 1;
        }
        return chunk.substring(start);
    }

    private static String collapseWhitespace(String text) {
        return text.replaceAll("\\s+", " ").strip();
    }
}
