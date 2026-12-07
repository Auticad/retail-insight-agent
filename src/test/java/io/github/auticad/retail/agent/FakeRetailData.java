package io.github.auticad.retail.agent;

import io.github.auticad.retail.exception.DatabaseException;
import io.github.auticad.retail.service.CategoryKpi;
import io.github.auticad.retail.service.MonthOverMonth;
import io.github.auticad.retail.service.MonthlyRevenue;
import io.github.auticad.retail.service.ProductRank;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Dati di prova con cifre note: due negozi, due mesi. Nessun database. */
class FakeRetailData implements RetailData {

    static final LocalDate OCT = LocalDate.of(2026, 10, 1);
    static final LocalDate NOV = LocalDate.of(2026, 11, 1);

    int calls;
    boolean broken;

    private void check() throws DatabaseException {
        calls++;
        if (broken) {
            throw new DatabaseException("database spento", new java.sql.SQLException("connessione rifiutata"));
        }
    }

    @Override
    public List<MonthlyRevenue> revenueByStoreAndMonth() throws DatabaseException {
        check();
        return List.of(
                new MonthlyRevenue("S1", "Monza", OCT, new BigDecimal("88000.00")),
                new MonthlyRevenue("S1", "Monza", NOV, new BigDecimal("78659.12")),
                new MonthlyRevenue("S2", "Seregno", OCT, new BigDecimal("50000.00")),
                new MonthlyRevenue("S2", "Seregno", NOV, new BigDecimal("55000.00")));
    }

    @Override
    public List<ProductRank> topProductsByMargin(LocalDate from, LocalDate to, int limit) throws DatabaseException {
        check();
        return List.of(new ProductRank("P1", "Cappotto lana", new BigDecimal("9100.50")),
                new ProductRank("P2", "Sciarpa", new BigDecimal("4000.00"))).subList(0, Math.min(limit, 2));
    }

    @Override
    public List<CategoryKpi> marginByCategory(LocalDate from, LocalDate to) throws DatabaseException {
        check();
        return List.of(new CategoryKpi("accessori", new BigDecimal("33617.39"), new BigDecimal("20885.00"), new BigDecimal("62.13"), 8),
                new CategoryKpi("capispalla", new BigDecimal("97250.45"), new BigDecimal("51375.00"), new BigDecimal("52.83"), 6));
    }

    @Override
    public List<MonthOverMonth> monthOverMonth() throws DatabaseException {
        check();
        return List.of(
                new MonthOverMonth("S1", OCT, new BigDecimal("88000.00"), null, 1),
                new MonthOverMonth("S2", OCT, new BigDecimal("50000.00"), null, 2),
                new MonthOverMonth("S1", NOV, new BigDecimal("78659.12"), new BigDecimal("-10.61"), 1),
                new MonthOverMonth("S2", NOV, new BigDecimal("55000.00"), new BigDecimal("10.00"), 2));
    }
}
