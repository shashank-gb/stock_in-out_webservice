package com.metalutensils.stockinout.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ApiLoggingFilter extends OncePerRequestFilter {

    private static final String API_PREFIX = "/api/v1/";
    private static final String SSE_STREAM_PATH = "/api/v1/agent/chat";
    private static final int MAX_GET_RESPONSE_LOG_LENGTH = 4000;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = getRequestPath(request);
        if (!path.startsWith(API_PREFIX)) {
            return true;
        }
        return path.startsWith(SSE_STREAM_PATH);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        ContentCachingRequestWrapper wrappedRequest = new ContentCachingRequestWrapper(request);
        ContentCachingResponseWrapper wrappedResponse = new ContentCachingResponseWrapper(response);

        long startTime = System.currentTimeMillis();
        try {
            filterChain.doFilter(wrappedRequest, wrappedResponse);
        } finally {
            long duration = System.currentTimeMillis() - startTime;
            logRequestAndResponse(wrappedRequest, wrappedResponse, duration);
            wrappedResponse.copyBodyToResponse();
        }
    }

    private void logRequestAndResponse(ContentCachingRequestWrapper request, ContentCachingResponseWrapper response, long duration) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        String query = request.getQueryString();
        String queryPart = (query != null && !query.isBlank()) ? " (query: " + query + ")" : "";

        // Request Body
        String requestBody = getPayload(request.getContentAsByteArray());
        String reqBodyLog = requestBody.isEmpty() ? "<empty>" : requestBody;
        log.info("--> [{}] {}{} | Body: {}", method, path, queryPart, reqBodyLog);

        // Response Body
        String responseBody = getPayload(response.getContentAsByteArray());
        String resBodyLog;
        if (responseBody.isEmpty()) {
            resBodyLog = "<empty>";
        } else if ("GET".equalsIgnoreCase(method) && responseBody.length() > MAX_GET_RESPONSE_LOG_LENGTH) {
            resBodyLog = responseBody.substring(0, MAX_GET_RESPONSE_LOG_LENGTH)
                    + "... [truncated " + (responseBody.length() - MAX_GET_RESPONSE_LOG_LENGTH) + " chars]";
        } else {
            resBodyLog = responseBody;
        }

        log.info("<-- [{}] [{}] {} ({} ms) | Body: {}", response.getStatus(), method, path, duration, resBodyLog);
    }

    private String getPayload(byte[] buf) {
        if (buf == null || buf.length == 0) {
            return "";
        }
        return new String(buf, StandardCharsets.UTF_8).trim();
    }

    private String getRequestPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }
}
