package com.prevenia.ask;

import com.prevenia.ingestion.ChunkMetadata;
import java.util.Map;
import java.util.Optional;
import org.springframework.ai.document.Document;

/** Fragmento recuperado de las guías, con lo necesario para el prompt y para la cita. */
record Fragment(String text, String document, String title, int page, String section, double score) {

    /** Devuelve vacío si al fragmento le faltan metadatos imprescindibles para citarlo. */
    static Optional<Fragment> from(Document document) {
        Map<String, Object> metadata = document.getMetadata();
        Object file = metadata.get(ChunkMetadata.DOCUMENT);
        Object page = metadata.get(ChunkMetadata.PAGE);
        if (!(file instanceof String fileName) || !(page instanceof Number pageNumber) || document.getText() == null) {
            return Optional.empty();
        }
        Object title = metadata.get(ChunkMetadata.TITLE);
        Object section = metadata.get(ChunkMetadata.SECTION);
        return Optional.of(new Fragment(
                document.getText(),
                fileName,
                title instanceof String t ? t : fileName,
                pageNumber.intValue(),
                section instanceof String s ? s : null,
                document.getScore() == null ? 0.0 : document.getScore()));
    }

    Citation citation() {
        return new Citation(document, title, page, section);
    }

    /** Clave para no repetir la misma página del mismo documento. */
    String sourceKey() {
        return document + "#" + page;
    }

    /** Texto de la cita en línea: "[documento, p. N]", con el nombre del fichero sin extensión. */
    String inlineLabel() {
        String name = document.toLowerCase().endsWith(".pdf") ? document.substring(0, document.length() - 4) : document;
        return "[" + name + ", p. " + page + "]";
    }
}
