package com.prevenia.ask;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class StreamingAnswerFilterTest {

    private static final List<Fragment> FRAGMENTS = List.of(
            new Fragment("texto uno", "ntp-715.pdf", "NTP 715", 5, null, 0.8),
            new Fragment("texto dos", "ntp-852.pdf", "NTP 852", 3, null, 0.7));

    /** Pasa los trozos por el filtro y devuelve todo lo emitido, incluido el final. */
    private static String run(String... chunks) {
        StreamingAnswerFilter filter = new StreamingAnswerFilter(FRAGMENTS);
        StringBuilder out = new StringBuilder();
        for (String chunk : chunks) {
            out.append(filter.accept(chunk));
        }
        return out.append(filter.finish()).toString();
    }

    @Test
    void plainTextPassesThroughUnchanged() {
        assertThat(run("Circula ", "con la carga ", "baja.")).isEqualTo("Circula con la carga baja.");
    }

    @Test
    void aMarkerSplitAcrossChunksIsRewrittenAsOneCitation() {
        assertThat(run("Revisa la placa ", "[F", "2", "] siempre.")).isEqualTo("Revisa la placa [ntp-852, p. 3] siempre.");
    }

    @Test
    void theUserNeverSeesTheRawMarkerEvenMidStream() {
        StreamingAnswerFilter filter = new StreamingAnswerFilter(FRAGMENTS);

        String partial = filter.accept("Texto [F");

        assertThat(partial).isEqualTo("Texto"); // el espacio se retiene por si la cita resulta repetida
        assertThat(partial).doesNotContain("[");
    }

    @Test
    void aMarkerPointingToANonExistentFragmentIsDropped() {
        assertThat(run("Dato [F9] fin.")).isEqualTo("Dato  fin.");
    }

    @Test
    void groupedMarkersBecomeSeveralCitations() {
        assertThat(run("Dato [F1, F2].")).isEqualTo("Dato [ntp-715, p. 5] [ntp-852, p. 3].");
    }

    @Test
    void bracketsThatAreNotCitationsAreKept() {
        assertThat(run("Ver apartado [4] y [sic].")).isEqualTo("Ver apartado [4] y [sic].");
    }

    @Test
    void anUnclosedBracketIsReleasedAtTheEnd() {
        assertThat(run("Texto [F1 sin cerrar")).isEqualTo("Texto [F1 sin cerrar");
    }

    @Test
    void aVeryLongBracketIsNotHeldBackForever() {
        String longText = "[" + "a".repeat(100);

        assertThat(run(longText)).isEqualTo(longText);
    }

    @Test
    void thinkingBlocksAreRemoved() {
        assertThat(run("<think>pienso mucho</think>Respuesta final.")).isEqualTo("Respuesta final.");
    }

    @Test
    void aThinkingBlockSplitAcrossManyChunksIsRemoved() {
        assertThat(run("<thi", "nk>razono", " un rato</th", "ink>", "Hola.")).isEqualTo("Hola.");
    }

    @Test
    void aLessThanSignThatIsNotAThinkTagPasses() {
        assertThat(run("Si x < 3 y <b> negrita")).isEqualTo("Si x < 3 y <b> negrita");
    }

    @Test
    void anUnfinishedThinkingBlockEmitsNothing() {
        assertThat(run("Antes. <think>sigo pensando sin cerrar")).isEqualTo("Antes. ");
    }

    @Test
    void aTagCutAtTheVeryEndIsReleasedAsText() {
        assertThat(run("Texto <thi")).isEqualTo("Texto <thi");
    }

    @Test
    void aCitationRepeatedInTheSameParagraphIsShownOnlyOnce() {
        assertThat(run("Revisa frenos [F1], luces [F1] y bocina [F1].", ""))
                .isEqualTo("Revisa frenos [ntp-715, p. 5], luces y bocina.");
    }

    @Test
    void aRepeatedCitationSplitAcrossChunksIsAlsoDropped() {
        assertThat(run("Frenos [F", "1], luces [F1", "] fin.")).isEqualTo("Frenos [ntp-715, p. 5], luces fin.");
    }

    @Test
    void differentSourcesAreAllKept() {
        assertThat(run("Uno [F1] y dos [F2] y otra vez uno [F1].", ""))
                .isEqualTo("Uno [ntp-715, p. 5] y dos [ntp-852, p. 3] y otra vez uno.");
    }

    @Test
    void aNewParagraphCitesTheSameSourceAgain() {
        assertThat(run("Uno [F1].\n\nDos [F1].")).isEqualTo("Uno [ntp-715, p. 5].\n\nDos [ntp-715, p. 5].");
    }

    @Test
    void theStreamedTextMatchesWhatTheFinalRewriteProduces() {
        String raw = "Frenos [F1], luces [F1], placas [F2].\n- Item [F1]\n- Otro [F1]\n\nNuevo párrafo [F1] y [F1].";
        String streamed = run(raw.split("(?<=\\G.{3})"));

        assertThat(streamed).isEqualTo(CitationRewriter.rewrite(raw, FRAGMENTS).text());
    }

    @Test
    void listItemsOnConsecutiveLinesShareTheParagraph() {
        assertThat(run("- Uno [F1].\n- Dos [F1].\n- Tres [F1].")).isEqualTo("- Uno [ntp-715, p. 5].\n- Dos.\n- Tres.");
    }
}
