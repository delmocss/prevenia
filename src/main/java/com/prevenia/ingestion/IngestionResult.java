package com.prevenia.ingestion;

/**
 * Resultado de ingerir un PDF.
 *
 * @param chunks fragmentos guardados; 0 si el documento no cambió y no se tocó nada
 */
public record IngestionResult(String filename, Status status, int chunks) {

    public enum Status {
        /** PDF nuevo: se guardaron sus fragmentos. */
        INGESTED,
        /** PDF con el mismo nombre pero distinto contenido: se reemplazaron sus fragmentos. */
        UPDATED,
        /** Mismo nombre y mismo hash: no se hizo nada. */
        UNCHANGED
    }
}
