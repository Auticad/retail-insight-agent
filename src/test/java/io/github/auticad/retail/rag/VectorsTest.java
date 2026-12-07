package io.github.auticad.retail.rag;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VectorsTest {

    @Test
    void normalizedVectorsHaveLengthOne() {
        float[] v = Vectors.normalize(new float[]{3, 4});
        assertEquals(0.6f, v[0], 1e-6);
        assertEquals(0.8f, v[1], 1e-6);
        assertEquals(1.0, Vectors.dot(v, v), 1e-6);
    }

    @Test
    void cosineIgnoresLengthAndSeesDirection() {
        assertEquals(1.0, Vectors.cosine(new float[]{1, 2}, new float[]{10, 20}), 1e-6);
        assertEquals(0.0, Vectors.cosine(new float[]{1, 0}, new float[]{0, 5}), 1e-6);
        assertEquals(-1.0, Vectors.cosine(new float[]{1, 1}, new float[]{-2, -2}), 1e-6);
    }

    @Test
    void aZeroVectorHasNoDirection() {
        assertThrows(IllegalArgumentException.class, () -> Vectors.normalize(new float[]{0, 0, 0}));
    }

    @Test
    void differentDimensionsAreRefusedWithAClearMessage() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Vectors.dot(new float[]{1, 2, 3}, new float[]{1, 2}));
        assertTrue(e.getMessage().contains("3 e 2"));
    }

    @Test
    void theLiteralUsesDotsAndBracketsWhateverTheLocale() {
        java.util.Locale previous = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.ITALY);
            assertEquals("[0.50000000,-0.25000000]", Vectors.toLiteral(new float[]{0.5f, -0.25f}));
        } finally {
            java.util.Locale.setDefault(previous);
        }
    }
}
