package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Fatturato di un negozio in un mese; month è il primo giorno del mese. */
public record MonthlyRevenue(String storeId, String city, LocalDate month, BigDecimal revenue) {
}
