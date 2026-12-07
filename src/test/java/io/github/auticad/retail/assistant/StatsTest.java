package io.github.auticad.retail.assistant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StatsTest {

    @Test
    void sevenOutOfTenAndEightOutOfTenCannotBeTold() {
        double[] seven = Stats.wilson(7, 10);
        double[] eight = Stats.wilson(8, 10);
        assertEquals(0.397, seven[0], 0.005);
        assertEquals(0.892, seven[1], 0.005);
        assertEquals(0.490, eight[0], 0.005);
        assertEquals(0.943, eight[1], 0.005);
        assertTrue(eight[0] < seven[1], "gli intervalli si sovrappongono");
    }

    @Test
    void thirtyQuestionsNarrowTheIntervalButNotByMuch() {
        double[] ten = Stats.wilson(7, 10);
        double[] thirty = Stats.wilson(21, 30);
        assertTrue(thirty[1] - thirty[0] < ten[1] - ten[0]);
        assertEquals(0.52, thirty[0], 0.01);
        assertEquals(0.83, thirty[1], 0.01);
    }

    @Test
    void theExtremesStayInsideZeroAndOne() {
        assertEquals(0.0, Stats.wilson(0, 30)[0], 1e-9);
        assertTrue(Stats.wilson(0, 30)[1] > 0.05, "zero errori su 30 non è «zero rischio»");
        assertEquals(1.0, Stats.wilson(30, 30)[1], 1e-9);
        assertTrue(Stats.wilson(30, 30)[0] < 0.95);
    }

    @Test
    void invalidCountsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> Stats.wilson(1, 0));
        assertThrows(IllegalArgumentException.class, () -> Stats.wilson(11, 10));
        assertThrows(IllegalArgumentException.class, () -> Stats.wilson(-1, 10));
    }

    @Test
    void errorsCompoundAlongAChain() {
        assertEquals(0.774, Stats.chain(0.95, 5), 0.001);
        assertEquals(0.590, Stats.chain(0.90, 5), 0.001);
        assertEquals(1.0, Stats.chain(0.5, 0), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> Stats.chain(1.2, 3));
    }
}
