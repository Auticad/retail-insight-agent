package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Costruttore di JSON Schema per i parametri di uno strumento.
 * Lo schema è la parte dello strumento che il modello legge per sapere quali argomenti fornire:
 * descrizioni chiare valgono più di qualsiasi altra rifinitura.
 *
 * Usa un sottoinsieme volutamente piccolo (oggetto piatto con stringhe, interi, date ed enumerazioni):
 * è quello che tutti i modelli capiscono, e additionalProperties=false impedisce argomenti inventati.
 */
public final class JsonSchema {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ObjectNode properties = MAPPER.createObjectNode();
    private final List<String> required = new ArrayList<>();

    private JsonSchema() {
    }

    public static JsonSchema object() {
        return new JsonSchema();
    }

    public JsonSchema string(String name, String description, boolean isRequired) {
        add(name, "string", description, isRequired);
        return this;
    }

    /** Una data ISO: il formato è scritto nella descrizione perché il modello lo rispetti. */
    public JsonSchema date(String name, String description, boolean isRequired) {
        ObjectNode p = add(name, "string", description + " (formato AAAA-MM-GG)", isRequired);
        p.put("format", "date");
        return this;
    }

    /** Un mese nel formato AAAA-MM. */
    public JsonSchema month(String name, String description, boolean isRequired) {
        ObjectNode p = add(name, "string", description + " (formato AAAA-MM)", isRequired);
        p.put("pattern", "^\\d{4}-\\d{2}$");
        return this;
    }

    public JsonSchema integer(String name, String description, int min, int max, boolean isRequired) {
        ObjectNode p = add(name, "integer", description, isRequired);
        p.put("minimum", min);
        p.put("maximum", max);
        return this;
    }

    public JsonSchema enumeration(String name, String description, List<String> values, boolean isRequired) {
        ObjectNode p = add(name, "string", description, isRequired);
        ArrayNode array = p.putArray("enum");
        values.forEach(array::add);
        return this;
    }

    public ObjectNode build() {
        ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        schema.set("properties", properties.deepCopy());
        ArrayNode req = schema.putArray("required");
        required.forEach(req::add);
        schema.put("additionalProperties", false);
        return schema;
    }

    private ObjectNode add(String name, String type, String description, boolean isRequired) {
        if (properties.has(name)) {
            throw new IllegalArgumentException("parametro già definito: " + name);
        }
        ObjectNode p = properties.putObject(name);
        p.put("type", type);
        p.put("description", description);
        if (isRequired) {
            required.add(name);
        }
        return p;
    }
}
