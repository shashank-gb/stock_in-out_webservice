package com.metalutensils.stockinout.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ApiLoggingFilterTest {

    private ApiLoggingFilter filter;
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        filter = new ApiLoggingFilter();
        filterChain = mock(FilterChain.class);
    }

    @Test
    @DisplayName("shouldNotFilter returns true for OPTIONS preflight requests")
    void shouldSkipOptionsRequests() {
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/api/v1/products");
        assertThat(filter.shouldNotFilter(request)).isTrue();
    }

    @Test
    @DisplayName("shouldNotFilter returns true for non /api/v1 paths")
    void shouldSkipNonApiRequests() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        assertThat(filter.shouldNotFilter(request)).isTrue();
    }

    @Test
    @DisplayName("shouldNotFilter returns true for /api/v1/agent/chat SSE stream")
    void shouldSkipAgentChatStream() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/agent/chat");
        assertThat(filter.shouldNotFilter(request)).isTrue();
    }

    @Test
    @DisplayName("shouldNotFilter returns false for regular /api/v1 requests")
    void shouldFilterRegularApiRequests() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/products");
        assertThat(filter.shouldNotFilter(request)).isFalse();
    }

    @Test
    @DisplayName("doFilterInternal copies response body back so client receives payload")
    void shouldCopyResponseBodyToClient() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/stock/adjust");
        request.setContent("{\"product_id\":\"123\",\"delta\":5}".getBytes(StandardCharsets.UTF_8));
        request.setContentType("application/json");

        MockHttpServletResponse response = new MockHttpServletResponse();

        doAnswer(invocation -> {
            var res = invocation.getArgument(1, jakarta.servlet.http.HttpServletResponse.class);
            res.getOutputStream().write("{\"status\":\"ok\"}".getBytes(StandardCharsets.UTF_8));
            return null;
        }).when(filterChain).doFilter(any(), any());

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getContentAsString()).isEqualTo("{\"status\":\"ok\"}");
    }
}
