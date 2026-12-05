package io.github.auticad.retail.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PseudonymizerTest {

    @Test
    void masksAndRestores() {
        String text = "Sono la cliente C123456, scrivetemi a anna.rossi@example.com o al 333 000 0000.";
        Pseudonymizer.Masked m = Pseudonymizer.mask(text);
        assertEquals("Sono la cliente [TESSERA_1], scrivetemi a [EMAIL_1] o al [TEL_1].", m.text());
        assertEquals(text, Pseudonymizer.unmask(m.text(), m.mapping()));
    }

    @Test
    void recognisesCommonPhoneFormats() {
        for (String phone : new String[] {"+39 333 000 0000", "3330000000", "039 000000", "333.000.0000", "0039 333 000 0000"}) {
            assertEquals("tel [TEL_1]!", Pseudonymizer.mask("tel " + phone + "!").text(), phone);
        }
    }

    @Test
    void leavesPricesDatesAndLongCodesAlone() {
        for (String text : new String[] {"pagata 129,00 euro il 2026-11-03", "taglia 46, 3x2", "codice 80012345678901234",
                "ordine A3330000000"}) {
            assertEquals(text, Pseudonymizer.mask(text).text());
        }
    }

    @Test
    void namesAreNotCoveredAndThisIsKnown() {
        assertTrue(Pseudonymizer.mask("Mario è stato scortese").text().contains("Mario"));
    }
}
