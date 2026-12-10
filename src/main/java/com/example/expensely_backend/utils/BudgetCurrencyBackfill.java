package com.example.expensely_backend.utils;

import com.example.expensely_backend.model.Budget;
import com.example.expensely_backend.repository.BudgetRepository;
import com.example.expensely_backend.service.ExchangeRateService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

@Component
public class BudgetCurrencyBackfill {
	private static final Logger logger = LoggerFactory.getLogger(BudgetCurrencyBackfill.class);
	private static final String BASE_CURRENCY = "USD";

	private final BudgetRepository budgetRepository;
	private final ExchangeRateService exchangeRateService;
	private final DataSource dataSource;

	public BudgetCurrencyBackfill(BudgetRepository budgetRepository, ExchangeRateService exchangeRateService, DataSource dataSource) {
		this.budgetRepository = budgetRepository;
		this.exchangeRateService = exchangeRateService;
		this.dataSource = dataSource;
	}

	private boolean hasColumn(String tableName, String columnName) {
		try (Connection connection = dataSource.getConnection();
		     ResultSet columns = connection.getMetaData().getColumns(null, null, tableName, columnName)) {
			return columns.next();
		} catch (Exception e) {
			logger.warn("Failed to inspect column {} on {}: {}", columnName, tableName, e.getMessage());
			return false;
		}
	}

	@EventListener(ApplicationReadyEvent.class)
	@Transactional
	public void backfillMissingCurrencySnapshots() {
		if (!hasColumn("budgets", "currency") || !hasColumn("budgets",
				"base_currency_amount") ||
				!hasColumn("budgets", "exchange_rate")) {
			logger.info("Skipping budgets currency backfill; schema columns not found yet.");
			return;
		}
		List<Budget> budgets =
				budgetRepository.findBudgetNeedingCurrencyOrThresholdRepair();

		if (!budgets.isEmpty()) {
			List<Budget> repaired = new ArrayList<>();
			for (Budget b : budgets) {
				String currency = b.getCurrency() == null || b.getCurrency().isBlank()
						? BASE_CURRENCY : b.getCurrency().trim().toUpperCase(java.util.Locale.ROOT);
				if (b.getAmountLimit() == null || b.getAmountLimit().signum() <= 0) {
					logger.warn("Skipping budget {} with invalid limit during currency backfill.", b.getId());
					continue;
				}
				if (b.getCurrency() == null || b.getBaseCurrencyAmount() == null || b.getExchangeRate() == null) {
					BigDecimal rate;
					BigDecimal baseAmount;
					try {
						rate = exchangeRateService.getUsdToCurrencyRate(currency);
						baseAmount = exchangeRateService.convertToUsd(b.getAmountLimit(), currency);
					} catch (IllegalArgumentException e) {
						logger.warn("Skipping budget {} during currency backfill: {}", b.getId(), e.getMessage());
						continue;
					}
					b.setExchangeRate(rate);
					b.setBaseCurrencyAmount(baseAmount);
				}
				b.setCurrency(currency);
				BigDecimal spent = b.getAmountSpent() == null ? BigDecimal.ZERO : b.getAmountSpent();
				BigDecimal baseAmount = b.getBaseCurrencyAmount();
				b.setThreshold50Crossed(spent.multiply(BigDecimal.valueOf(100)).compareTo(baseAmount.multiply(BigDecimal.valueOf(50))) >= 0);
				b.setThreshold75Crossed(spent.multiply(BigDecimal.valueOf(100)).compareTo(baseAmount.multiply(BigDecimal.valueOf(75))) >= 0);
				b.setThreshold100Crossed(spent.compareTo(baseAmount) >= 0);
				repaired.add(b);
			}
			budgetRepository.saveAll(repaired);
			logger.info("Backfilled currency snapshots and threshold flags for {} budgets.",
					repaired.size());
		}

	}
}
