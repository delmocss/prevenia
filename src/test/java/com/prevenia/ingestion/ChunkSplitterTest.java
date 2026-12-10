package com.prevenia.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChunkSplitterTest {

    @Test
    void shortTextIsASingleChunk() {
        List<String> chunks = new ChunkSplitter(100, 20).split("Usa guantes al mover cajas.");

        assertThat(chunks).containsExactly("Usa guantes al mover cajas.");
    }

    @Test
    void blankOrNullTextProducesNoChunks() {
        ChunkSplitter splitter = new ChunkSplitter(100, 20);

        assertThat(splitter.split("")).isEmpty();
        assertThat(splitter.split("   \n \n  ")).isEmpty();
        assertThat(splitter.split(null)).isEmpty();
    }

    @Test
    void whitespaceAndLineBreaksInsideAParagraphAreCollapsed() {
        List<String> chunks = new ChunkSplitter(100, 0).split("Primera   línea\ncontinúa\taquí.");

        assertThat(chunks).containsExactly("Primera línea continúa aquí.");
    }

    @Test
    void paragraphsAreKeptWholeWhenTheyFit() {
        String text = "Párrafo uno.\n\nPárrafo dos.\n\nPárrafo tres.";

        List<String> chunks = new ChunkSplitter(25, 0).split(text);

        assertThat(chunks).containsExactly("Párrafo uno. Párrafo dos.", "Párrafo tres.");
    }

    @Test
    void noChunkExceedsTheMaximumSize() {
        String text = "Esta es una frase de prueba para trocear. ".repeat(60);

        List<String> chunks = new ChunkSplitter(200, 40).split(text);

        assertThat(chunks).hasSizeGreaterThan(5);
        assertThat(chunks).allSatisfy(chunk -> assertThat(chunk.length()).isLessThanOrEqualTo(200));
    }

    @Test
    void consecutiveChunksShareTheOverlap() {
        String text = "Alfa bravo charlie delta eco foxtrot golf hotel india juliett kilo lima mike november oscar papa.";

        List<String> chunks = new ChunkSplitter(40, 15).split(text);

        assertThat(chunks).hasSizeGreaterThan(1);
        for (int i = 1; i < chunks.size(); i++) {
            String previous = chunks.get(i - 1);
            String firstWordOfNext = chunks.get(i).split(" ")[0];
            assertThat(previous).as("el fragmento %d arranca con texto del anterior", i).contains(firstWordOfNext);
        }
    }

    @Test
    void zeroOverlapRepeatsNothing() {
        String text = "uno dos tres cuatro cinco seis siete ocho nueve diez";

        List<String> chunks = new ChunkSplitter(20, 0).split(text);

        assertThat(String.join(" ", chunks)).isEqualTo(text);
    }

    @Test
    void everyWordSurvivesTheSplit() {
        String text = "Las carretillas elevadoras deben circular con la carga baja y el mástil inclinado hacia atrás. "
                + "Nunca se debe transportar a personas sobre las horquillas. ".repeat(10);

        List<String> chunks = new ChunkSplitter(120, 30).split(text);

        String joined = String.join(" ", chunks);
        for (String word : text.split("\\s+")) {
            assertThat(joined).contains(word);
        }
    }

    @Test
    void aWordLongerThanTheChunkIsCutHard() {
        List<String> chunks = new ChunkSplitter(10, 0).split("x".repeat(25));

        assertThat(chunks).containsExactly("x".repeat(10), "x".repeat(10), "x".repeat(5));
    }

    @Test
    void aTrailingChunkMadeOnlyOfOverlapIsNotEmitted() {
        List<String> chunks = new ChunkSplitter(20, 10).split("palabra uno dos tres.");

        assertThat(chunks).noneMatch(String::isBlank);
        assertThat(chunks.get(chunks.size() - 1)).contains("tres.");
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThatThrownBy(() -> new ChunkSplitter(0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChunkSplitter(100, 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChunkSplitter(100, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
