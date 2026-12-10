package com.prevenia.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.prevenia.support.TestPdfs;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfPageExtractorTest {

    @TempDir
    Path dir;

    @Test
    void extractsOnePageEntryPerPdfPageNumberedFromOne() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("x.pdf"), "X", "Texto de la primera.", "Texto de la segunda.");

        List<PdfPageExtractor.Page> pages = PdfPageExtractor.extract(pdf);

        assertThat(pages).extracting(PdfPageExtractor.Page::number).containsExactly(1, 2);
        assertThat(pages.get(0).text()).contains("primera").doesNotContain("segunda");
        assertThat(pages.get(1).text()).contains("segunda").doesNotContain("primera");
    }

    @Test
    void aBlankPageHasNoText() throws Exception {
        Path pdf = TestPdfs.create(dir.resolve("x.pdf"), "X", "Con texto.", " ");

        List<PdfPageExtractor.Page> pages = PdfPageExtractor.extract(pdf);

        assertThat(pages).hasSize(2);
        assertThat(pages.get(1).text()).isBlank();
    }

    @Test
    void joinsWordsSplitByAHyphenAtTheEndOfALine() {
        assertThat(PdfPageExtractor.clean("Mantener los pasi-\nllos despejados")).isEqualTo("Mantener los pasillos despejados");
    }

    @Test
    void removesSoftHyphens() {
        assertThat(PdfPageExtractor.clean("conduc­tores")).isEqualTo("conductores");
    }

    @Test
    void keepsLegitimateHyphensAndListDashes() {
        assertThat(PdfPageExtractor.clean("socio-económico y NTP-852\n- primer punto\n- segundo"))
                .isEqualTo("socio-económico y NTP-852\n- primer punto\n- segundo");
    }
}
