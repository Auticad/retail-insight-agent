package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RetailToolsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final FakeRetailData data = new FakeRetailData();
    private final ToolBox box = new ToolBox(new RetailTools(data).all());

    private JsonNode ok(String tool, String args) throws Exception {
        ToolBox.Outcome o = box.execute(tool, args);
        assertFalse(o.failed(), o.content());
        return JSON.readTree(o.content());
    }

    private String error(String tool, String args) {
        ToolBox.Outcome o = box.execute(tool, args);
        assertTrue(o.failed(), o.content());
        return o.content();
    }

    @Test
    void everyToolHasADescriptionAndAnObjectSchema() {
        for (Tool t : new RetailTools(data).all()) {
            assertTrue(t.description().length() > 30, t.name());
            assertEquals("object", t.parameters().path("type").asText(), t.name());
            assertFalse(t.parameters().path("additionalProperties").asBoolean(true), t.name());
        }
    }

    @Test
    void listStoresReturnsCodeAndCity() throws Exception {
        JsonNode r = ok("list_stores", "{}");
        assertEquals(2, r.size());
        assertEquals("S1", r.get(0).path("store_id").asText());
        assertEquals("Monza", r.get(0).path("city").asText());
    }

    @Test
    void monthOverMonthFiltersMonthAndStore() throws Exception {
        JsonNode all = ok("month_over_month", "{\"month\":\"2026-11\"}");
        assertEquals(2, all.size());
        JsonNode monza = ok("month_over_month", "{\"month\":\"2026-11\",\"store_id\":\"s1\"}");   // il codice è accettato anche in minuscolo
        assertEquals(1, monza.size());
        assertEquals(-10.61, monza.get(0).path("change_pct").asDouble(), 0.0001);
        assertEquals(1, monza.get(0).path("rank").asInt());
    }

    @Test
    void theFirstMonthKeepsNullInsteadOfZero() throws Exception {
        JsonNode oct = ok("month_over_month", "{\"month\":\"2026-10\",\"store_id\":\"S1\"}");
        assertTrue(oct.get(0).path("change_pct").isNull());
    }

    @Test
    void anUnknownMonthExplainsWhichAreAvailable() {
        String e = error("month_over_month", "{\"month\":\"2025-01\"}");
        assertTrue(e.contains("nessun dato per il mese 2025-01"), e);
        assertTrue(e.contains("2026-10, 2026-11"), e);
    }

    @Test
    void anUnknownStoreExplainsTheValidCodes() {
        String e = error("monthly_revenue", "{\"store_id\":\"S9\"}");
        assertTrue(e.contains("negozio sconosciuto: S9"), e);
        assertTrue(e.contains("S1, S2"), e);
    }

    @Test
    void monthlyRevenueWithoutFiltersReturnsEverything() throws Exception {
        assertEquals(4, ok("monthly_revenue", "{}").size());
        assertEquals(2, ok("monthly_revenue", "{\"month\":\"2026-10\"}").size());
        JsonNode one = ok("monthly_revenue", "{\"month\":\"2026-11\",\"store_id\":\"S2\"}");
        assertEquals(55000.00, one.get(0).path("revenue").asDouble(), 0.001);
    }

    @Test
    void dateArgumentsAreValidated() {
        assertTrue(error("margin_by_category", "{\"from\":\"2026-11-01\"}").contains("manca il parametro «to»"));
        assertTrue(error("margin_by_category", "{\"from\":\"ieri\",\"to\":\"2026-11-30\"}").contains("non è una data valida"));
        assertTrue(error("margin_by_category", "{\"from\":\"2026-12-01\",\"to\":\"2026-11-01\"}").contains("precede"));
    }

    @Test
    void limitIsBoundedAndDefaulted() throws Exception {
        assertEquals(2, ok("top_products_by_margin", "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\"}").size());
        assertEquals(1, ok("top_products_by_margin", "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\",\"limit\":1}").size());
        assertTrue(error("top_products_by_margin", "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\",\"limit\":1000}").contains("fuori intervallo"));
        assertTrue(error("top_products_by_margin", "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\",\"limit\":\"tanti\"}").contains("numero intero"));
    }

    @Test
    void marginByCategoryReturnsPercentages() throws Exception {
        JsonNode r = ok("margin_by_category", "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\"}");
        assertEquals("accessori", r.get(0).path("category").asText());
        assertEquals(62.13, r.get(0).path("margin_pct").asDouble(), 0.0001);
    }

    @Test
    void aDatabaseFailureIsAnInternalErrorNotAValidationOne() {
        data.broken = true;
        ToolBox.Outcome o = box.execute("list_stores", "{}");
        assertTrue(o.failed());
        assertTrue(o.detail().contains("DatabaseException"), o.detail());
    }

    @Test
    void toolNamesAreUnique() {
        List<String> names = new RetailTools(data).all().stream().map(Tool::name).toList();
        assertEquals(names.size(), names.stream().distinct().count());
    }
}
