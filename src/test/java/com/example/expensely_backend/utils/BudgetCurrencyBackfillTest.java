package com.example.expensely_backend.utils;

import com.example.expensely_backend.model.Budget;
import com.example.expensely_backend.repository.BudgetRepository;
import com.example.expensely_backend.service.ExchangeRateService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetCurrencyBackfillTest {
	@Mock private BudgetRepository budgetRepository;
	@Mock private ExchangeRateService exchangeRateService;
	@Mock private DataSource dataSource;
	@Mock private Connection connection;
	@Mock private DatabaseMetaData metadata;
	@Mock private ResultSet columns;

	@Test
	void repairsFlagsWhenSnapshotAlreadyExists() throws Exception {
		when(dataSource.getConnection()).thenReturn(connection);
		when(connection.getMetaData()).thenReturn(metadata);
		when(metadata.getColumns(isNull(), isNull(), anyString(), anyString())).thenReturn(columns);
		when(columns.next()).thenReturn(true);

		Budget budget = new Budget();
		budget.setCurrency("USD");
		budget.setAmountLimit(new BigDecimal("100.00"));
		budget.setBaseCurrencyAmount(new BigDecimal("100.00"));
		budget.setExchangeRate(BigDecimal.ONE);
		budget.setAmountSpent(new BigDecimal("120.00"));
		when(budgetRepository.findBudgetNeedingCurrencyOrThresholdRepair()).thenReturn(List.of(budget));

		new BudgetCurrencyBackfill(budgetRepository, exchangeRateService, dataSource)
				.backfillMissingCurrencySnapshots();

		assertTrue(budget.isThreshold100Crossed());
		assertEquals(0, budget.getBaseCurrencyAmount().compareTo(new BigDecimal("100.00")));
		verifyNoInteractions(exchangeRateService);
		verify(budgetRepository).saveAll(List.of(budget));
	}

	@Test
	void repairsMissingSnapshotWithoutChangingCurrencyAndFlags() throws Exception {
		when(dataSource.getConnection()).thenReturn(connection);
		when(connection.getMetaData()).thenReturn(metadata);
		when(metadata.getColumns(isNull(), isNull(), anyString(), anyString())).thenReturn(columns);
		when(columns.next()).thenReturn(true);

		Budget budget = new Budget();
		budget.setCurrency("EUR");
		budget.setAmountLimit(new BigDecimal("100.00"));
		budget.setAmountSpent(new BigDecimal("120.00"));
		when(budgetRepository.findBudgetNeedingCurrencyOrThresholdRepair()).thenReturn(List.of(budget));
		when(exchangeRateService.getUsdToCurrencyRate("EUR")).thenReturn(new BigDecimal("0.90"));
		when(exchangeRateService.convertToUsd(new BigDecimal("100.00"), "EUR"))
				.thenReturn(new BigDecimal("111.11"));

		new BudgetCurrencyBackfill(budgetRepository, exchangeRateService, dataSource)
				.backfillMissingCurrencySnapshots();

		assertEquals("EUR", budget.getCurrency());
		assertEquals(0, budget.getBaseCurrencyAmount().compareTo(new BigDecimal("111.11")));
		assertEquals(0, budget.getExchangeRate().compareTo(new BigDecimal("0.90")));
		assertTrue(budget.isThreshold50Crossed());
		assertTrue(budget.isThreshold75Crossed());
		assertTrue(budget.isThreshold100Crossed());
		verify(budgetRepository).saveAll(List.of(budget));
	}
}
