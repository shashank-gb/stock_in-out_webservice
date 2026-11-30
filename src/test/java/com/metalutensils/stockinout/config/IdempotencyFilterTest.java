package com.metalutensils.stockinout.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class IdempotencyFilterTest {

    private IdempotencyFilter filter;

    @BeforeEach
    void setUp() {
        filter = new IdempotencyFilter();
        filter.clearCache();
    }

    @Test
    @DisplayName("Should pass through without caching when HTTP method is GET (non-mutating)")
    void shouldPassThroughWhenNotMutating() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/products");
        request.addHeader("X-Idempotency-Key", "key-get-123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        FilterChain chain = mock(FilterChain.class);
        doAnswer(i -> {
            HttpServletResponse res = i.getArgument(1);
            res.setStatus(200);
            res.getWriter().write("[]");
            return null;
        }).when(chain).doFilter(any(), any());

        filter.doFilter(request, response, chain);

        verify(chain, times(1)).doFilter(any(), any());
        assertThat(filter.getCacheSize()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    @DisplayName("Should intercept all mutating HTTP methods (POST, PUT, PATCH, DELETE) when key is present")
    void shouldInterceptAllMutatingMethods(String method) throws ServletException, IOException {
        String key = "key-" + method;
        String responseBody = "{\"method\":\"" + method + "\"}";

        FilterChain chain = mock(FilterChain.class);
        doAnswer(i -> {
            HttpServletResponse res = i.getArgument(1);
            int status = "DELETE".equalsIgnoreCase(method) ? 204 : 200;
            res.setStatus(status);
            res.setContentType("application/json");
            if (!"DELETE".equalsIgnoreCase(method)) {
                res.getOutputStream().write(responseBody.getBytes(StandardCharsets.UTF_8));
            }
            return null;
        }).when(chain).doFilter(any(), any());

        // First request: executes downstream
        MockHttpServletRequest req1 = new MockHttpServletRequest(method, "/api/v1/items");
        req1.addHeader("X-Idempotency-Key", key);
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filter.doFilter(req1, res1, chain);

        int expectedStatus = "DELETE".equalsIgnoreCase(method) ? 204 : 200;
        assertThat(res1.getStatus()).isEqualTo(expectedStatus);
        verify(chain, times(1)).doFilter(any(), any());
        assertThat(filter.getCacheSize()).isEqualTo(1);

        // Replayed duplicate request: returns cached without calling downstream chain again
        MockHttpServletRequest req2 = new MockHttpServletRequest(method, "/api/v1/items");
        req2.addHeader("X-Idempotency-Key", key);
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filter.doFilter(req2, res2, chain);

        assertThat(res2.getStatus()).isEqualTo(expectedStatus);
        assertThat(res2.getHeader("X-Cache-Lookup")).isEqualTo("HIT");
        assertThat(res2.getHeader("X-Idempotency-Key")).isEqualTo(key);
        verify(chain, times(1)).doFilter(any(), any());
    }

    @Test
    @DisplayName("Concurrent duplicate requests with same X-Idempotency-Key are serialized and execute downstream only ONCE")
    void shouldSerializeConcurrentDuplicateRequests() throws Exception {
        String key = "concurrent-tx-key-100";
        CountDownLatch executionStarted = new CountDownLatch(1);
        CountDownLatch proceedExecution = new CountDownLatch(1);
        AtomicInteger downstreamInvocations = new AtomicInteger(0);

        FilterChain chain = mock(FilterChain.class);
        doAnswer(i -> {
            downstreamInvocations.incrementAndGet();
            executionStarted.countDown();
            // Simulate 100ms in-flight execution
            proceedExecution.await(5, TimeUnit.SECONDS);

            HttpServletResponse res = i.getArgument(1);
            res.setStatus(201);
            res.setContentType("application/json");
            res.getOutputStream().write("{\"created\":true}".getBytes(StandardCharsets.UTF_8));
            return null;
        }).when(chain).doFilter(any(), any());

        ExecutorService executor = Executors.newFixedThreadPool(2);

        // Task 1: in-flight request
        Callable<MockHttpServletResponse> task1 = () -> {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/transactions");
            req.addHeader("X-Idempotency-Key", key);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            return res;
        };

        // Task 2: concurrent duplicate request arriving while task 1 is in-flight
        Callable<MockHttpServletResponse> task2 = () -> {
            // Wait until task 1 is inside chain.doFilter
            executionStarted.await(2, TimeUnit.SECONDS);
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/transactions");
            req.addHeader("X-Idempotency-Key", key);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            return res;
        };

        Future<MockHttpServletResponse> future1 = executor.submit(task1);
        Future<MockHttpServletResponse> future2 = executor.submit(task2);

        // Allow execution to finish
        executionStarted.await(2, TimeUnit.SECONDS);
        Thread.sleep(50); // Ensure thread 2 enters while thread 1 is still running
        proceedExecution.countDown();

        MockHttpServletResponse res1 = future1.get(5, TimeUnit.SECONDS);
        MockHttpServletResponse res2 = future2.get(5, TimeUnit.SECONDS);
        executor.shutdown();

        // Both return 201 Created with same payload
        assertThat(res1.getStatus()).isEqualTo(201);
        assertThat(res1.getContentAsString()).isEqualTo("{\"created\":true}");

        assertThat(res2.getStatus()).isEqualTo(201);
        assertThat(res2.getContentAsString()).isEqualTo("{\"created\":true}");
        assertThat(res2.getHeader("X-Cache-Lookup")).isEqualTo("HIT");

        // Downstream was executed exactly ONCE
        assertThat(downstreamInvocations.get()).isEqualTo(1);
        verify(chain, times(1)).doFilter(any(), any());
    }

    @Test
    @DisplayName("Should evict key when downstream returns non-2xx status (4xx/5xx) so client can retry")
    void shouldEvictKeyOnNon2xxResponse() throws ServletException, IOException {
        String key = "failed-key-1";
        FilterChain chain = mock(FilterChain.class);
        doAnswer(i -> {
            HttpServletResponse res = i.getArgument(1);
            res.setStatus(400);
            res.getWriter().write("{\"error\":\"Bad request\"}");
            return null;
        }).when(chain).doFilter(any(), any());

        MockHttpServletRequest req1 = new MockHttpServletRequest("POST", "/api/v1/transactions");
        req1.addHeader("X-Idempotency-Key", key);
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filter.doFilter(req1, res1, chain);

        assertThat(res1.getStatus()).isEqualTo(400);
        // Key was evicted
        assertThat(filter.getCacheSize()).isZero();

        // Retry request executes downstream again
        MockHttpServletRequest req2 = new MockHttpServletRequest("POST", "/api/v1/transactions");
        req2.addHeader("X-Idempotency-Key", key);
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filter.doFilter(req2, res2, chain);

        verify(chain, times(2)).doFilter(any(), any());
    }

    @Test
    @DisplayName("Should evict key when downstream throws exception so client can retry")
    void shouldEvictKeyOnException() throws ServletException, IOException {
        String key = "exception-key-1";
        FilterChain chain = mock(FilterChain.class);
        doThrow(new RuntimeException("Database timeout")).when(chain).doFilter(any(), any());

        MockHttpServletRequest req1 = new MockHttpServletRequest("POST", "/api/v1/transactions");
        req1.addHeader("X-Idempotency-Key", key);
        MockHttpServletResponse res1 = new MockHttpServletResponse();

        try {
            filter.doFilter(req1, res1, chain);
        } catch (RuntimeException ignored) {}

        // Key was evicted after exception
        assertThat(filter.getCacheSize()).isZero();
    }

    @Test
    @DisplayName("Should process different keys independently")
    void shouldProcessDifferentKeysIndependently() throws ServletException, IOException {
        FilterChain chain = mock(FilterChain.class);
        doAnswer(i -> {
            HttpServletResponse res = i.getArgument(1);
            res.setStatus(200);
            res.getWriter().write("{\"ok\":true}");
            return null;
        }).when(chain).doFilter(any(), any());

        MockHttpServletRequest req1 = new MockHttpServletRequest("PATCH", "/api/v1/products/123");
        req1.addHeader("X-Idempotency-Key", "key-A");
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filter.doFilter(req1, res1, chain);

        MockHttpServletRequest req2 = new MockHttpServletRequest("PATCH", "/api/v1/products/456");
        req2.addHeader("X-Idempotency-Key", "key-B");
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filter.doFilter(req2, res2, chain);

        verify(chain, times(2)).doFilter(any(), any());
        assertThat(filter.getCacheSize()).isEqualTo(2);
    }
}
