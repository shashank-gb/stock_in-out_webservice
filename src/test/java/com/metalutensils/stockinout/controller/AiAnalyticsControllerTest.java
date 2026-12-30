package com.metalutensils.stockinout.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.metalutensils.stockinout.dto.AiChartType;
import com.metalutensils.stockinout.dto.AiChatResponse;
import com.metalutensils.stockinout.dto.AskRequest;
import com.metalutensils.stockinout.exception.GlobalExceptionHandler;
import com.metalutensils.stockinout.service.AiAnalyticsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AiAnalyticsController.class)
@Import(GlobalExceptionHandler.class)
class AiAnalyticsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AiAnalyticsService aiAnalyticsService;

    @Test
    @DisplayName("POST /api/v1/ai/ask returns structured AiChatResponse with HTTP 200")
    void shouldReturnStructuredAiChatResponse() throws Exception {
        AiChatResponse mockResponse = new AiChatResponse(
                "Here is today's total sales revenue.",
                AiChartType.KPI,
                "Today's Sales Revenue",
                null,
                List.of("total_revenue"),
                List.of(Map.of("total_revenue", new BigDecimal("12500.50"))),
                "SELECT COALESCE(SUM(total_amount), 0) AS total_revenue FROM transactions WHERE type = 'SALE'"
        );
        when(aiAnalyticsService.ask("What are today's sales?")).thenReturn(mockResponse);

        AskRequest request = new AskRequest("What are today's sales?");

        mockMvc.perform(post("/api/v1/ai/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Here is today's total sales revenue."))
                .andExpect(jsonPath("$.chartType").value("KPI"))
                .andExpect(jsonPath("$.chartTitle").value("Today's Sales Revenue"))
                .andExpect(jsonPath("$.yAxisKeys[0]").value("total_revenue"))
                .andExpect(jsonPath("$.data[0].total_revenue").value(12500.50))
                .andExpect(jsonPath("$.executedSql").exists());
    }

    @Test
    @DisplayName("POST /api/v1/ai/ask returns HTTP 400 when question is blank")
    void shouldReturn400WhenQuestionIsBlank() throws Exception {
        AskRequest request = new AskRequest("   ");

        mockMvc.perform(post("/api/v1/ai/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }
}
