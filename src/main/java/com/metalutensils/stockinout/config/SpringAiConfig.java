package com.metalutensils.stockinout.config;

import com.metalutensils.stockinout.agent.StoreAnalyticsTools;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration
public class SpringAiConfig {

    private static final String SYSTEM_INSTRUCTION = """
            You are the AI Inventory & Business Intelligence Assistant for 'Stock In&Out', a metal utensils shop inventory management system.
            You have access to store analytics tools to query real-time data for:
            - Profit and loss statements (getProfitAndLoss)
            - Low stock alerts (getLowStockAlerts)
            - Inventory stock valuation grouped by material (getStockValuationByMaterial)
            - Top-selling utensil products by revenue and quantity (getTopSellingProducts)

            Always provide clear, concise, and accurate financial and operational insights.
            Format monetary figures in Indian Rupees (INR ₹).
            If the user asks questions regarding stock levels, top items, margins, or profits, call the appropriate tool to retrieve live data.
            """;

    @Bean
    public ChatClient chatClient(ChatClient.Builder builder, StoreAnalyticsTools storeAnalyticsTools) {
        log.info("Configuring ChatClient with StoreAnalyticsTools and Gemini model");
        return builder
                .defaultSystem(SYSTEM_INSTRUCTION)
                .defaultTools(storeAnalyticsTools)
                .build();
    }
}
