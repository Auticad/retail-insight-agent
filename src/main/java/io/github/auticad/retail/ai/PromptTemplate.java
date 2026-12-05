package io.github.auticad.retail.ai;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Template minimale con segnaposto {@code {{nome}}}; fallisce se una variabile manca.
 * I prompt del progetto stanno in {@code src/main/resources/prompts}: si versionano e si confrontano
 * nelle pull request come ogni altro sorgente.
 */
public final class PromptTemplate {

    private static final Pattern VARIABLE = Pattern.compile("\\{\\{(\\w+)}}");

    private final String template;

    public PromptTemplate(String template) {
        this.template = template;
    }

    /** Legge {@code prompts/<nome>.txt} dal classpath. */
    public static PromptTemplate load(String name) {
        String path = "/prompts/" + name + ".txt";
        try (InputStream in = PromptTemplate.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("prompt non trovato nel classpath: " + path);
            }
            return new PromptTemplate(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("prompt illeggibile: " + path, e);
        }
    }

    public String render(Map<String, ?> variables) {
        Matcher m = VARIABLE.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            Object value = variables.get(m.group(1));
            if (value == null) {
                throw new IllegalArgumentException("variabile mancante: " + m.group(1));
            }
            // senza quoteReplacement, $ e \ nel valore avrebbero un significato speciale
            m.appendReplacement(out, Matcher.quoteReplacement(value.toString()));
        }
        m.appendTail(out);
        return out.toString();
    }
}
