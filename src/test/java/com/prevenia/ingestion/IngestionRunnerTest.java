package com.prevenia.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.prevenia.ingestion.IngestionResult.Status;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.DefaultApplicationArguments;

class IngestionRunnerTest {

    @TempDir
    Path dir;

    private final PdfIngestionService service = mock(PdfIngestionService.class);

    private IngestionRunner runnerFor(Path guidesDir) {
        return new IngestionRunner(service, new IngestionProperties(guidesDir, 1000, 150));
    }

    @Test
    void ingestsOnlyPdfFiles() throws Exception {
        Path a = Files.createFile(dir.resolve("a.pdf"));
        Path b = Files.createFile(dir.resolve("B.PDF"));
        Files.createFile(dir.resolve("notas.txt"));
        Files.createDirectory(dir.resolve("subcarpeta.pdf"));
        when(service.ingest(any())).thenReturn(new IngestionResult("x", Status.INGESTED, 1));

        runnerFor(dir).run(new DefaultApplicationArguments());

        verify(service).ingest(a);
        verify(service).ingest(b);
        verify(service, org.mockito.Mockito.times(2)).ingest(any());
    }

    @Test
    void aFailingPdfDoesNotStopTheOthersButTheRunFails() throws Exception {
        Path bad = Files.createFile(dir.resolve("a-mal.pdf"));
        Path good = Files.createFile(dir.resolve("b-bien.pdf"));
        when(service.ingest(eq(bad))).thenThrow(new IllegalStateException("sin texto"));
        when(service.ingest(eq(good))).thenReturn(new IngestionResult("b-bien.pdf", Status.INGESTED, 3));

        assertThatThrownBy(() -> runnerFor(dir).run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("1 documento");

        verify(service).ingest(good);
    }

    @Test
    void failsClearlyWhenTheFolderDoesNotExist() {
        Path missing = dir.resolve("no-existe");

        assertThatThrownBy(() -> runnerFor(missing).run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no-existe");
    }

    @Test
    void anEmptyFolderIngestsNothingAndDoesNotFail() throws Exception {
        runnerFor(dir).run(new DefaultApplicationArguments());

        verify(service, never()).ingest(any());
        assertThat(Files.list(dir).count()).isZero();
    }
}
