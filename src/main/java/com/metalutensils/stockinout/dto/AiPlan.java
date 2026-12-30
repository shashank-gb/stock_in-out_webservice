package com.metalutensils.stockinout.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AiPlan(
        String sqlQuery,
        AiChartType chartType,
        String chartTitle,
        String xAxisKey,
        List<String> yAxisKeys,
        String explanation
) {}
