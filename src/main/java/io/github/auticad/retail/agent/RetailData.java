package io.github.auticad.retail.agent;

import io.github.auticad.retail.exception.DatabaseException;
import io.github.auticad.retail.repository.JdbcAnalyticsRepository;
import io.github.auticad.retail.service.CategoryKpi;
import io.github.auticad.retail.service.MonthOverMonth;
import io.github.auticad.retail.service.MonthlyRevenue;
import io.github.auticad.retail.service.ProductRank;

import java.time.LocalDate;
import java.util.List;

/**
 * I dati che gli strumenti dell'agente possono leggere: solo interrogazioni, nessuna scrittura.
 * È un'interfaccia perché gli strumenti si provano senza database (nei test la implementa una classe finta)
 * e perché il confine dei permessi dell'agente è scritto qui, in quattro metodi di sola lettura.
 */
public interface RetailData {

    List<MonthlyRevenue> revenueByStoreAndMonth() throws DatabaseException;

    List<ProductRank> topProductsByMargin(LocalDate from, LocalDate to, int limit) throws DatabaseException;

    List<CategoryKpi> marginByCategory(LocalDate from, LocalDate to) throws DatabaseException;

    List<MonthOverMonth> monthOverMonth() throws DatabaseException;

    /** Adattatore verso le query sul database già scritte nella guida D. */
    static RetailData from(JdbcAnalyticsRepository repository) {
        return new RetailData() {
            @Override
            public List<MonthlyRevenue> revenueByStoreAndMonth() throws DatabaseException {
                return repository.revenueByStoreAndMonth();
            }

            @Override
            public List<ProductRank> topProductsByMargin(LocalDate from, LocalDate to, int limit) throws DatabaseException {
                return repository.topProductsByMargin(from, to, limit);
            }

            @Override
            public List<CategoryKpi> marginByCategory(LocalDate from, LocalDate to) throws DatabaseException {
                return repository.marginByCategory(from, to);
            }

            @Override
            public List<MonthOverMonth> monthOverMonth() throws DatabaseException {
                return repository.monthOverMonth();
            }
        };
    }
}
