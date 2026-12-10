package com.example.expensely_backend.dto;

import java.util.List;
import java.math.BigDecimal;

public record AiInsightsResponse(
        AiInsightStatusDto refresh,
        List<AiInsightDto> insights,
        String displayCurrency,
        BigDecimal usdToDisplayRate
) {
	public AiInsightsResponse(AiInsightStatusDto refresh, List<AiInsightDto> insights) {
		this(refresh, insights, "USD", BigDecimal.ONE);
	}
}
