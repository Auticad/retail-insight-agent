package io.github.auticad.retail.ai;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sostituisce email, telefoni italiani e tessere fedeltà con segnaposto, prima che un testo arrivi al modello.
 *
 * Le espressioni regolari coprono i casi comuni, non tutti: i nomi di persona, per esempio, restano.
 * La pseudonimizzazione riduce il rischio ma non lo annulla, e per il GDPR i dati pseudonimizzati
 * restano dati personali.
 */
public final class Pseudonymizer {

    /** Testo mascherato e tabella per ripristinare i valori; la tabella non va inviata al modello. */
    public record Masked(String text, Map<String, String> mapping) {
    }

    private static final Map<String, Pattern> RULES = new LinkedHashMap<>();

    static {
        RULES.put("EMAIL", Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+"));
        // i limiti ai due lati evitano di mascherare un pezzo di un codice più lungo (ordini, codici a barre)
        RULES.put("TEL", Pattern.compile(
                "(?<![\\w+])(?:(?:\\+39|0039)[\\s.-]?)?(?:3\\d{2}|0\\d{1,3})[\\s./-]?\\d{3,4}[\\s.-]?\\d{3,4}(?!\\d)"));
        RULES.put("TESSERA", Pattern.compile("\\b[Cc]\\d{6}\\b"));
    }

    private Pseudonymizer() {
    }

    public static Masked mask(String text) {
        Map<String, String> mapping = new LinkedHashMap<>();
        String out = text;
        for (var rule : RULES.entrySet()) {
            Matcher m = rule.getValue().matcher(out);
            StringBuilder sb = new StringBuilder();
            int n = 0;
            while (m.find()) {
                String key = "[" + rule.getKey() + "_" + (++n) + "]";
                mapping.put(key, m.group());
                m.appendReplacement(sb, Matcher.quoteReplacement(key));
            }
            m.appendTail(sb);
            out = sb.toString();
        }
        return new Masked(out, mapping);
    }

    public static String unmask(String text, Map<String, String> mapping) {
        String out = text;
        for (var e : mapping.entrySet()) {
            out = out.replace(e.getKey(), e.getValue());
        }
        return out;
    }
}
