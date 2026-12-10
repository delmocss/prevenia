package com.prevenia.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.prevenia.support.TestPdfs;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfSectionResolverTest {

    @TempDir
    Path dir;

    @Test
    void aPageTakesTheLastBookmarkThatStartedOnOrBeforeIt() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("x.pdf"), "X", List.of("Introducción@1", "Riesgos@3", "Medidas@4"),
                "uno", "dos", "tres", "cuatro", "cinco");

        PdfSectionResolver resolver = PdfSectionResolver.from(pdf);

        assertThat(resolver.sectionFor(1)).contains("Introducción");
        assertThat(resolver.sectionFor(2)).contains("Introducción");
        assertThat(resolver.sectionFor(3)).contains("Riesgos");
        assertThat(resolver.sectionFor(4)).contains("Medidas");
        assertThat(resolver.sectionFor(5)).contains("Medidas");
    }

    @Test
    void pagesBeforeTheFirstBookmarkHaveNoSection() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("x.pdf"), "X", List.of("Capítulo@2"), "portada", "texto");

        PdfSectionResolver resolver = PdfSectionResolver.from(pdf);

        assertThat(resolver.sectionFor(1)).isEmpty();
        assertThat(resolver.sectionFor(2)).contains("Capítulo");
    }

    @Test
    void aPdfWithoutBookmarksHasNoSections() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("x.pdf"), "X", "uno", "dos");

        PdfSectionResolver resolver = PdfSectionResolver.from(pdf);

        assertThat(resolver.sectionFor(1)).isEmpty();
        assertThat(resolver.sectionFor(2)).isEmpty();
    }
}
