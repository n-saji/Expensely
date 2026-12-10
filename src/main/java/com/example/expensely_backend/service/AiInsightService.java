package com.example.expensely_backend.service;

import com.example.expensely_backend.dto.AiInsightDto;
import com.example.expensely_backend.dto.AiInsightStatusDto;
import com.example.expensely_backend.dto.AiInsightsResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
public class AiInsightService {
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final ExchangeRateService exchangeRateService;

    public AiInsightService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper, ExchangeRateService exchangeRateService) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.exchangeRateService = exchangeRateService;
    }

    @Transactional(readOnly = true)
    public AiInsightsResponse getCurrent(UUID userId) {
        LocalDate period = currentPeriod();
        AiInsightStatusDto status = getStatus(userId, period);
        List<AiInsightDto> insights = jdbcTemplate.query("""
                SELECT i.id, i.insight_type, i.severity, i.title, i.description,
                       i.recommendation, i.category, i.confidence,
                       i.supporting_metrics::text, i.generated_at, i.subject_key,
                       f.action AS feedback_action
                FROM user_ai_refresh_state s
                JOIN ai_insights i
                  ON i.user_id = s.user_id
                 AND i.period_start = s.relevant_period
                 AND i.generation_id = s.active_generation_id
                LEFT JOIN ai_insight_feedback f ON f.user_id = i.user_id
                 AND f.relevant_period = i.period_start AND f.subject_key = i.subject_key
                WHERE s.user_id = ? AND s.relevant_period = ?
                  AND (f.action IS NULL OR f.action NOT IN ('DISMISSED', 'EXPECTED')
                       OR (f.action = 'EXPECTED' AND i.insight_type NOT IN ('NEW_EXPENSE', 'SPENDING_ANOMALY')))
                ORDER BY i.display_order, i.generated_at DESC
                """, (rs, rowNum) -> mapInsight(rs), userId, period);
        String preferred = jdbcTemplate.queryForObject("SELECT currency FROM users WHERE id = ?", String.class, userId);
        String displayCurrency = preferred == null ? "USD" : preferred.toUpperCase(java.util.Locale.ROOT);
        BigDecimal rate;
        try {
            rate = exchangeRateService.getUsdToCurrencyRate(displayCurrency);
        } catch (IllegalArgumentException exception) {
            displayCurrency = "USD";
            rate = BigDecimal.ONE;
        }
        return new AiInsightsResponse(status, insights, displayCurrency, rate);
    }

    @Transactional(readOnly = true)
    public AiInsightStatusDto getStatus(UUID userId) {
        return getStatus(userId, currentPeriod());
    }

    private AiInsightStatusDto getStatus(UUID userId, LocalDate period) {
        List<AiInsightStatusDto> states = jdbcTemplate.query("""
                SELECT status, current_data_version, processed_data_version,
                       last_generated_at, next_eligible_at, last_error_category
                FROM user_ai_refresh_state
                WHERE user_id = ? AND relevant_period = ?
                """, (rs, rowNum) -> new AiInsightStatusDto(
                rs.getString("status"),
                rs.getLong("current_data_version") > rs.getLong("processed_data_version"),
                period,
                rs.getObject("last_generated_at", OffsetDateTime.class),
                rs.getObject("next_eligible_at", OffsetDateTime.class),
                rs.getString("last_error_category")
        ), userId, period);

        if (states.isEmpty()) {
            return new AiInsightStatusDto("NOT_AVAILABLE", true, period, null, null, null);
        }
        return states.get(0);
    }

    private AiInsightDto mapInsight(ResultSet rs) throws SQLException {
        try {
            JsonNode metrics = objectMapper.readTree(rs.getString("supporting_metrics"));
            return new AiInsightDto(
                    rs.getObject("id", UUID.class),
                    rs.getString("insight_type"),
                    rs.getString("severity"),
                    rs.getString("title"),
                    rs.getString("description"),
                    rs.getString("recommendation"),
                    rs.getString("category"),
                    rs.getString("confidence"),
                    metrics,
                    rs.getObject("generated_at", OffsetDateTime.class),
                    rs.getString("subject_key"),
                    rs.getString("feedback_action")
            );
        } catch (Exception exception) {
            throw new SQLException("Invalid stored insight metrics", exception);
        }
    }

    private LocalDate currentPeriod() {
        return LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1);
    }

    @Transactional
    public void setFeedback(UUID userId, UUID insightId, String action) {
        if (!"DISMISSED".equals(action) && !"EXPECTED".equals(action)) {
            throw new IllegalArgumentException("Unsupported feedback action");
        }
        List<String[]> matches = jdbcTemplate.query("""
                SELECT i.subject_key, i.insight_type FROM ai_insights i
                JOIN user_ai_refresh_state s ON s.user_id = i.user_id
                 AND s.relevant_period = i.period_start AND s.active_generation_id = i.generation_id
                WHERE i.id = ? AND i.user_id = ? AND i.period_start = ?
                """, (rs, index) -> new String[]{rs.getString(1), rs.getString(2)}, insightId, userId, currentPeriod());
        if (matches.isEmpty() || matches.get(0)[0] == null) {
            throw new IllegalArgumentException("Insight not found in the active month");
        }
        if ("EXPECTED".equals(action) && !List.of("NEW_EXPENSE", "SPENDING_ANOMALY").contains(matches.get(0)[1])) {
            throw new IllegalArgumentException("Only unexpected spending can be marked expected");
        }
        jdbcTemplate.update("""
                INSERT INTO ai_insight_feedback (user_id, relevant_period, subject_key, action)
                VALUES (?, ?, ?, ?) ON CONFLICT (user_id, relevant_period, subject_key)
                DO UPDATE SET action = EXCLUDED.action, updated_at = NOW()
                """, userId, currentPeriod(), matches.get(0)[0], action);
    }

    @Transactional
    public void clearFeedback(UUID userId, UUID insightId) {
        jdbcTemplate.update("""
                DELETE FROM ai_insight_feedback f USING ai_insights i
                WHERE i.id = ? AND i.user_id = ? AND f.user_id = i.user_id
                  AND f.relevant_period = i.period_start AND f.subject_key = i.subject_key
                """, insightId, userId);
    }
}
