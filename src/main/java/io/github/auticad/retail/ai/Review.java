package io.github.auticad.retail.ai;

import java.time.LocalDate;

/** Una recensione di un cliente: il testo è libero e non fidato. */
public record Review(String id, String storeId, LocalDate date, String text) {
}
