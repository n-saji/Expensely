package com.example.expensely_backend.repository;

import com.example.expensely_backend.model.Budget;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public interface BudgetRepository extends JpaRepository<Budget, UUID> {

	@Query("SELECT b FROM Budget b WHERE b.user.id = ?1 and b.isActive = true " +
			"ORDER BY CASE WHEN b.amountLimit IS NULL OR b.amountLimit <= 0 THEN 0 " +
			"ELSE COALESCE(b.amountSpent, 0) / b.baseCurrencyAmount END DESC, b.updatedAt DESC")
	List<Budget> findActiveBudgetsByUserId(UUID userId);

	@Query("SELECT b FROM Budget b " +
			"ORDER BY CASE WHEN b.amountLimit IS NULL OR b.amountLimit <= 0 THEN 0 " +
			"ELSE COALESCE(b.amountSpent, 0) / b.baseCurrencyAmount END DESC, b.updatedAt DESC")
	List<Budget> findAllOrderByUtilizationDesc();

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT b FROM Budget b WHERE b.user.id = ?1 and b.category.id = ?2 and b.isActive = true")
	Budget findActiveBudgetByUserIdAndCategoryIdForUpdate(UUID userId, UUID categoryId);

	Boolean existsByUserIdAndCategoryIdAndIsActiveTrue(UUID userId, UUID categoryId);

	@Query("SELECT b FROM Budget b WHERE b.endDate < ?1 and b.isActive = true " +
			"ORDER BY CASE WHEN b.amountLimit IS NULL OR b.amountLimit <= 0 THEN 0 " +
			"ELSE COALESCE(b.amountSpent, 0) / b.baseCurrencyAmount END DESC, b.updatedAt DESC")
	List<Budget> findBudgetByEndDateBeforeAndIsActiveTrue(LocalDate today);


	@Query(value = "SELECT * FROM budgets b WHERE b.currency IS NULL " +
			"OR b.base_currency_amount IS NULL OR b.exchange_rate IS NULL " +
			"OR (b.base_currency_amount > 0 AND (" +
			"b.threshold_50_crossed <> (COALESCE(b.amount_spent, 0) >= b.base_currency_amount * 0.50) OR " +
			"b.threshold_75_crossed <> (COALESCE(b.amount_spent, 0) >= b.base_currency_amount * 0.75) OR " +
			"b.threshold_100_crossed <> (COALESCE(b.amount_spent, 0) >= b.base_currency_amount)))",
			nativeQuery = true)
	List<Budget> findBudgetNeedingCurrencyOrThresholdRepair();

	@Modifying
	@Query("DELETE FROM Budget b WHERE b.user.id = ?1 and b.category.id = ?2")
	void deleteByUserIdAndCategoryId(UUID userId, UUID categoryId);

	void deleteAllByUserId(UUID userId);
}
