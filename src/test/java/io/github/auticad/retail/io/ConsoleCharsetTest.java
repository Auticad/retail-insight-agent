package io.github.auticad.retail.io;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ConsoleCharsetTest {

    private static Optional<Charset> detect(Map<String, String> env, String os, String chcp) {
        return ConsoleCharset.detect(env::get, os, () -> chcp);
    }

    @Test
    void theNumberAtTheEndOfTheChcpAnswerIsTheCodePage() {
        assertEquals(Charset.forName("Cp850"), ConsoleCharset.fromChcp("Active code page: 850\r\n").orElseThrow());
        assertEquals(Charset.forName("Cp850"), ConsoleCharset.fromChcp("Tabella codici attiva: 850").orElseThrow());
        assertEquals(StandardCharsets.UTF_8, ConsoleCharset.fromChcp("Active code page: 65001").orElseThrow());
        assertEquals(Charset.forName("Cp1252"), ConsoleCharset.fromChcp("Active code page: 1252").orElseThrow());
    }

    @Test
    void anAnswerWithoutANumberOrWithAnUnknownCodePageChangesNothing() {
        assertTrue(ConsoleCharset.fromChcp(null).isEmpty());
        assertTrue(ConsoleCharset.fromChcp("").isEmpty());
        assertTrue(ConsoleCharset.fromChcp("comando non riconosciuto").isEmpty());
        assertTrue(ConsoleCharset.fromChcp("Active code page: 99999").isEmpty());
    }

    @Test
    void onlyWindowsAsksTheConsole() {
        assertTrue(detect(Map.of(), "Linux", "Active code page: 850").isEmpty());
        assertEquals(Charset.forName("Cp850"), detect(Map.of(), "Windows 11", "Active code page: 850").orElseThrow());
    }

    @Test
    void theEnvironmentVariableDecidesEverything() {
        assertEquals(StandardCharsets.UTF_8, detect(Map.of("CONSOLE_CHARSET", "UTF-8"), "Windows 11", "Active code page: 850").orElseThrow());
        assertTrue(detect(Map.of("CONSOLE_CHARSET", "none"), "Windows 11", "Active code page: 850").isEmpty());
        assertTrue(detect(Map.of("CONSOLE_CHARSET", "inesistente"), "Windows 11", "Active code page: 850").isEmpty());
    }
}
