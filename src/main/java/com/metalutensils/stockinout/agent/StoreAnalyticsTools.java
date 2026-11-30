package com.metalutensils.stockinout.agent;

import com.metalutensils.stockinout.dto.AgentDto;
import com.metalutensils.stockinout.service.AnalyticsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class StoreAnalyticsTools {

    private final AnalyticsService analyticsService;

    @Tool(description = "Calculates the Profit and Loss statement including total sales, total purchases, cost of goods sold, and gross profit in INR. Supports optional date range filters and material filtering (e.g., 'Brass', 'Copper', 'Stainless Steel').")
    public AgentDto.ProfitAndLossReport getProfitAndLoss(
            @ToolParam(description = "Start date in ISO format YYYY-MM-DD (optional, pass null or empty if no lower bound)", required = false)
            String startDate,
            @ToolParam(description = "End date in ISO format YYYY-MM-DD (optional, pass null or empty if no upper bound)", required = false)
            String endDate,
            @ToolParam(description = "Filter by material name, e.g. 'Brass', 'Copper', 'Stainless Steel', or 'ALL' (optional)", required = false)
            String materialName) {
        log.info("Tool invoked: getProfitAndLoss(startDate={}, endDate={}, material={})", startDate, endDate, materialName);
        return analyticsService.getProfitAndLoss(startDate, endDate, materialName);
    }

    @Tool(description = "Retrieves all active metal utensil products whose current stock is at or below their configured minimum stock alert threshold, including the deficit quantity.")
    public List<AgentDto.LowStockProductDto> getLowStockAlerts() {
        log.info("Tool invoked: getLowStockAlerts()");
        return analyticsService.getLowStockAlerts();
    }

    @Tool(description = "Calculates inventory stock valuation grouped by material category, detailing product counts, total quantities, total cost valuation, total retail valuation, and potential unrealized profit in INR.")
    public List<AgentDto.MaterialValuationDto> getStockValuationByMaterial() {
        log.info("Tool invoked: getStockValuationByMaterial()");
        return analyticsService.getStockValuationByMaterial();
    }

    @Tool(description = "Retrieves the top-selling utensils ranked by sales revenue and quantity within an optional date range.")
    public List<AgentDto.TopSellingProductDto> getTopSellingProducts(
            @ToolParam(description = "Start date in ISO format YYYY-MM-DD (optional)", required = false)
            String startDate,
            @ToolParam(description = "End date in ISO format YYYY-MM-DD (optional)", required = false)
            String endDate,
            @ToolParam(description = "Maximum number of top products to return (e.g. 5 or 10)", required = false)
            int limit) {
        log.info("Tool invoked: getTopSellingProducts(startDate={}, endDate={}, limit={})", startDate, endDate, limit);
        return analyticsService.getTopSellingProducts(startDate, endDate, limit);
    }
}
