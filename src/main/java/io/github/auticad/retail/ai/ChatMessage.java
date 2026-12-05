package io.github.auticad.retail.ai;

import java.util.Objects;
import java.util.Set;

/** Un messaggio della conversazione: role è "system", "user" o "assistant". */
public record ChatMessage(String role, String content) {

    private static final Set<String> ROLES = Set.of("system", "user", "assistant");

    public ChatMessage {
        Objects.requireNonNull(role, "ruolo obbligatorio");
        Objects.requireNonNull(content, "contenuto obbligatorio");
        if (!ROLES.contains(role)) {
            throw new IllegalArgumentException("ruolo non valido: " + role);
        }
    }

    public static ChatMessage system(String content) {
        return new ChatMessage("system", content);
    }

    public static ChatMessage user(String content) {
        return new ChatMessage("user", content);
    }

    public static ChatMessage assistant(String content) {
        return new ChatMessage("assistant", content);
    }
}
