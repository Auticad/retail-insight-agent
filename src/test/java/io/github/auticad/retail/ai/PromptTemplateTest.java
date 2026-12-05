package io.github.auticad.retail.ai;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PromptTemplateTest {

    @Test
    void replacesVariablesIncludingDollarsAndBackslashes() {
        PromptTemplate t = new PromptTemplate("a={{a}} b={{b}} a={{a}}");
        assertEquals("a=$1 b=C:\\dev a=$1", t.render(Map.of("a", "$1", "b", "C:\\dev")));
    }

    @Test
    void aMissingVariableIsAnError() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new PromptTemplate("{{schema}}").render(Map.of()));
        assertTrue(e.getMessage().contains("schema"));
    }

    @Test
    void projectPromptsAreOnTheClasspathAndComplete() {
        String classifier = ReviewClassifier.systemPrompt();
        ReviewClassifier.CATEGORIE.forEach(c -> assertTrue(classifier.contains(c), c));
        assertFalse(classifier.contains("{{"));
        String commentary = PromptTemplate.load("kpi-commentary").render(Map.of());
        assertTrue(commentary.contains("JSON"));            // richiesto da molti servizi in JSON mode
        assertThrows(IllegalStateException.class, () -> PromptTemplate.load("inesistente"));
    }
}
