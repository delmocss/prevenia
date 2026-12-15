package com.prevenia.ask;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class CitationRewriterTest {

    private static final Fragment F1 = new Fragment("texto uno", "ntp-715-carretillas.pdf", "NTP 715", 5, "Uso", 0.80);
    private static final Fragment F2 = new Fragment("texto dos", "ntp-852-estanterias.pdf", "NTP 852", 3, null, 0.70);
    private static final Fragment F3 = new Fragment("texto tres", "ntp-715-carretillas.pdf", "NTP 715", 5, "Uso", 0.60);
    private static final List<Fragment> FRAGMENTS = List.of(F1, F2, F3);

    @Test
    void replacesAMarkerWithTheCitationBuiltFromMetadata() {
        var result = CitationRewriter.rewrite("Circula con la carga baja [F1].", FRAGMENTS);

        assertThat(result.text()).isEqualTo("Circula con la carga baja [ntp-715-carretillas, p. 5].");
        assertThat(result.citations()).containsExactly(new Citation("ntp-715-carretillas.pdf", "NTP 715", 5, "Uso"));
    }

    @Test
    void citationsFollowTheOrderOfFirstAppearanceInTheAnswer() {
        var result = CitationRewriter.rewrite("Primero esto [F2]. Después aquello [F1].", FRAGMENTS);

        assertThat(result.citations()).extracting(Citation::document)
                .containsExactly("ntp-852-estanterias.pdf", "ntp-715-carretillas.pdf");
    }

    @Test
    void thePageOfADocumentIsCitedOnlyOnce() {
        // F1 y F3 son la misma página del mismo documento.
        var result = CitationRewriter.rewrite("Una cosa [F1] y otra [F3].", FRAGMENTS);

        assertThat(result.citations()).hasSize(1);
    }

    @Test
    void theSameCitationRepeatedBackToBackIsWrittenOnlyOnce() {
        // F1 y F3 son la misma página del mismo documento: dos marcadores seguidos darían la cita duplicada.
        var result = CitationRewriter.rewrite("Dato [F1] [F3].", FRAGMENTS);

        assertThat(result.text()).isEqualTo("Dato [ntp-715-carretillas, p. 5].");
    }

    @Test
    void acceptsSeveralMarkersInTheSameBracketGroup() {
        assertThat(CitationRewriter.rewrite("Dato [F1, F2].", FRAGMENTS).text())
                .isEqualTo("Dato [ntp-715-carretillas, p. 5] [ntp-852-estanterias, p. 3].");
        assertThat(CitationRewriter.rewrite("Dato [F1 y F2].", FRAGMENTS).citations()).hasSize(2);
        assertThat(CitationRewriter.rewrite("Dato [F1] [F2].", FRAGMENTS).citations()).hasSize(2);
    }

    @Test
    void markersAreCaseInsensitive() {
        assertThat(CitationRewriter.rewrite("Dato [f2].", FRAGMENTS).text())
                .isEqualTo("Dato [ntp-852-estanterias, p. 3].");
    }

    @Test
    void anInventedMarkerIsDroppedAndNeverBecomesACitation() {
        var result = CitationRewriter.rewrite("Dato cierto [F2]. Dato dudoso [F9].", FRAGMENTS);

        assertThat(result.text()).isEqualTo("Dato cierto [ntp-852-estanterias, p. 3]. Dato dudoso.");
        assertThat(result.citations()).extracting(Citation::document).containsExactly("ntp-852-estanterias.pdf");
    }

    @Test
    void zeroIsNotAValidFragmentNumber() {
        var result = CitationRewriter.rewrite("Dato [F0] [F1].", FRAGMENTS);

        assertThat(result.citations()).hasSize(1);
        assertThat(result.text()).doesNotContain("F0");
    }

    @Test
    void withoutValidMarkersItFallsBackToEveryConsultedPageWithoutDuplicates() {
        var result = CitationRewriter.rewrite("Respuesta sin marcadores.", FRAGMENTS);

        assertThat(result.text()).isEqualTo("Respuesta sin marcadores.");
        assertThat(result.citations()).extracting(Citation::page).containsExactly(5, 3);
    }

    @Test
    void whenEveryMarkerIsInventedItAlsoFallsBack() {
        var result = CitationRewriter.rewrite("Dato [F7].", FRAGMENTS);

        assertThat(result.text()).isEqualTo("Dato.");
        assertThat(result.citations()).hasSize(2);
    }

    @Test
    void bracketsThatAreNotMarkersAreLeftUntouched() {
        var result = CitationRewriter.rewrite("Ver el apartado [4] y la nota [sic] [F2].", FRAGMENTS);

        assertThat(result.text()).isEqualTo("Ver el apartado [4] y la nota [sic] [ntp-852-estanterias, p. 3].");
    }

    @Test
    void aMarkerGluedToThePunctuationGetsASpace() {
        assertThat(CitationRewriter.rewrite("Carga baja.[F1]", FRAGMENTS).text())
                .isEqualTo("Carga baja. [ntp-715-carretillas, p. 5]");
    }

    @Test
    void theSectionIsOmittedFromTheCitationWhenThereIsNone() {
        var result = CitationRewriter.rewrite("Dato [F2].", FRAGMENTS);

        assertThat(result.citations().get(0).section()).isNull();
    }

    @Test
    void aDocumentNameWithoutPdfExtensionIsUsedAsIs() {
        Fragment f = new Fragment("t", "documento", "Doc", 1, null, 0.9);

        assertThat(CitationRewriter.rewrite("Dato [F1].", List.of(f)).text()).isEqualTo("Dato [documento, p. 1].");
    }

    @Test
    void theSameCitationIsShownOnlyOncePerParagraph() {
        var result = CitationRewriter.rewrite("Frenos [F1], luces [F1] y bocina [F1].", FRAGMENTS);

        assertThat(result.text()).isEqualTo("Frenos [ntp-715-carretillas, p. 5], luces y bocina.");
        assertThat(result.citations()).hasSize(1);
    }

    @Test
    void aDifferentSourceInTheSameParagraphIsStillShown() {
        var result = CitationRewriter.rewrite("Uno [F1], dos [F2], otra vez uno [F1].", FRAGMENTS);

        assertThat(result.text())
                .isEqualTo("Uno [ntp-715-carretillas, p. 5], dos [ntp-852-estanterias, p. 3], otra vez uno.");
    }

    @Test
    void aNewParagraphCitesTheSameSourceAgain() {
        var result = CitationRewriter.rewrite("Uno [F1].\n\nDos [F1].", FRAGMENTS);

        assertThat(result.text())
                .isEqualTo("Uno [ntp-715-carretillas, p. 5].\n\nDos [ntp-715-carretillas, p. 5].");
    }

    @Test
    void twoFragmentsFromTheSamePageCountAsOneCitation() {
        // F1 y F3 son la misma página: citar las dos en el mismo párrafo no debe repetir la etiqueta.
        var result = CitationRewriter.rewrite("Uno [F1] y dos [F3].", FRAGMENTS);

        assertThat(result.text()).isEqualTo("Uno [ntp-715-carretillas, p. 5] y dos.");
    }

    @Test
    void listItemsOnConsecutiveLinesShareTheParagraphSoTheSourceIsShownOnce() {
        var result = CitationRewriter.rewrite("- Frenos [F1].\n- Luces [F1].\n- Bocina [F1].", FRAGMENTS);

        assertThat(result.text()).isEqualTo("- Frenos [ntp-715-carretillas, p. 5].\n- Luces.\n- Bocina.");
    }
}
