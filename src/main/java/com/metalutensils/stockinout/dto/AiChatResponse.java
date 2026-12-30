package com.metalutensils.stockinout.dto;

import java.util.List;
import java.util.Map;

public record AiChatResponse(
        String message,
        AiChartType chartType,
        String chartTitle,
        String xAxisKey,
        List<String> yAxisKeys,
        List<Map<String, Object>> data,
        String executedSql
) {}
