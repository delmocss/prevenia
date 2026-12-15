package com.prevenia.ingestion;

/**
 * Claves de los metadatos de cada fragmento en {@code vector_store.metadata}.
 * La fase 3 construye las citas leyendo estas claves, nunca el texto que genera el modelo.
 */
public final class ChunkMetadata {

    /** Nombre del fichero PDF; identifica el documento. */
    public static final String DOCUMENT = "document";
    /** Título legible (metadatos del PDF o, si no hay, el nombre del fichero). */
    public static final String TITLE = "title";
    /** Número de página, empezando en 1. */
    public static final String PAGE = "page";
    /** Sección según los marcadores del PDF; solo está si el PDF los tiene. */
    public static final String SECTION = "section";

    private ChunkMetadata() {
    }
}
