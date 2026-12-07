package io.github.auticad.retail.io;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sceglie la codifica con cui scrivere e leggere sulla console. Il sintomo da evitare è «ci├▓» al posto di «ciò»: il programma
 * scrive in UTF-8 e la console di Windows (di solito codice pagina 850 o 1252) legge un'altra codifica.
 *
 * Su Windows si chiede alla console il suo codice pagina vero (comando {@code chcp}) e si usa quello, senza dipendere da
 * Maven, dalla versione di Java o da un {@code chcp 65001} fatto o dimenticato. Altrove non si cambia nulla.
 * La variabile {@code CONSOLE_CHARSET} comanda su tutto: un nome di codifica (per esempio {@code UTF-8} o {@code Cp850})
 * oppure {@code none} per non toccare niente.
 */
public final class ConsoleCharset {

    private static final Pattern NUMBER = Pattern.compile("(\\d{3,5})\\s*\\.?\\s*$");

    private ConsoleCharset() {
    }

    /** La codifica da usare, oppure vuoto se si lascia quella predefinita di Java. */
    public static Optional<Charset> detect() {
        return detect(System::getenv, System.getProperty("os.name", ""), ConsoleCharset::askConsole);
    }

    static Optional<Charset> detect(Function<String, String> env, String osName, Supplier<String> chcpOutput) {
        String forced = env.apply("CONSOLE_CHARSET");
        if (forced != null && !forced.isBlank()) {
            String name = forced.strip();
            if (name.equalsIgnoreCase("none") || name.equalsIgnoreCase("default")) {
                return Optional.empty();
            }
            return charset(name);
        }
        if (!osName.toLowerCase(Locale.ROOT).contains("windows")) {
            return Optional.empty();
        }
        return fromChcp(chcpOutput.get());
    }

    /** Legge il numero alla fine di «Active code page: 850» o di «Tabella codici attiva: 850». */
    static Optional<Charset> fromChcp(String output) {
        if (output == null) {
            return Optional.empty();
        }
        Matcher m = NUMBER.matcher(output.strip());
        if (!m.find()) {
            return Optional.empty();
        }
        String page = m.group(1);
        return page.equals("65001") ? Optional.of(StandardCharsets.UTF_8) : charset("Cp" + page);
    }

    private static Optional<Charset> charset(String name) {
        try {
            return Optional.of(Charset.forName(name));
        } catch (RuntimeException e) {          // nome illegale o codifica non disponibile in questo Java
            return Optional.empty();
        }
    }

    private static String askConsole() {
        try {
            Process p = new ProcessBuilder("cmd", "/c", "chcp").redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), Charset.defaultCharset());
            if (!p.waitFor(3, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            return out;
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }
}
