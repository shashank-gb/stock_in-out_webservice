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
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.*;

/**
 * Hardened in-memory idempotency filter for offline-queued and concurrent mutating requests
 * (POST, PUT, PATCH, DELETE) under /api/v1/.
 * Uses CompletableFuture to serialize concurrent duplicate packets with the same X-Idempotency-Key,
 * caches 2xx responses for 24 hours, and evicts 4xx/5xx failures to allow legitimate retries.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String IDEMPOTENCY_HEADER = "X-Idempotency-Key";
    private static final String API_PREFIX = "/api/v1/";
    private static final Duration TTL = Duration.ofHours(24);
    private static final Set<String> MUTATING_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    public record CachedResponse(
            int status,
            String contentType,
            byte[] body,
            Instant expiresAt
    ) {
        public boolean isExpired() {
            return Instant.now().isAfter(expiresAt);
        }
    }

    private final ConcurrentMap<String, CompletableFuture<CachedResponse>> responseMap = new ConcurrentHashMap<>();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod();
        if (method == null || !MUTATING_METHODS.contains(method.toUpperCase())) {
            return true;
        }
        String path = getRequestPath(request);
        if (path == null || !path.startsWith(API_PREFIX)) {
            return true;
        }
        String key = request.getHeader(IDEMPOTENCY_HEADER);
        return key == null || key.isBlank();
    }

    private String getRequestPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String key = request.getHeader(IDEMPOTENCY_HEADER).trim();
        ContentCachingResponseWrapper wrappedResponse = new ContentCachingResponseWrapper(response);

        CompletableFuture<CachedResponse> newFuture = new CompletableFuture<>();
        CompletableFuture<CachedResponse> existingFuture = responseMap.putIfAbsent(key, newFuture);

        try {
            if (existingFuture != null) {
                // Request with this key is already in flight or already completed
                log.info("Request with key [{}] already in-flight or cached, awaiting result...", key);
                CachedResponse cached;
                try {
                    cached = existingFuture.get(30, TimeUnit.SECONDS);
                } catch (TimeoutException te) {
                    log.warn("Timed out waiting for in-flight request with key [{}]", key);
                    wrappedResponse.sendError(HttpServletResponse.SC_CONFLICT, "A request with the same idempotency key is currently processing.");
                    return;
                } catch (ExecutionException ee) {
                    log.warn("In-flight request failed with exception for key [{}], allowing retry", key);
                    responseMap.remove(key, existingFuture);
                    existingFuture = responseMap.putIfAbsent(key, newFuture);
                    if (existingFuture != null) {
                        wrappedResponse.sendError(HttpServletResponse.SC_CONFLICT, "Idempotent request conflict");
                        return;
                    }
                    cached = null;
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    wrappedResponse.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Request interrupted");
                    return;
                }

                if (cached != null) {
                    if (!cached.isExpired() && cached.status() >= 200 && cached.status() < 300) {
                        log.info("Idempotency HIT for key [{}], returning cached status: {}", key, cached.status());
                        writeCachedResponse(wrappedResponse, cached, key);
                        return;
                    } else {
                        // Cached response was expired or not 2xx - remove and allow re-execution
                        responseMap.remove(key, existingFuture);
                        existingFuture = responseMap.putIfAbsent(key, newFuture);
                        if (existingFuture != null) {
                            try {
                                cached = existingFuture.get(30, TimeUnit.SECONDS);
                                writeCachedResponse(wrappedResponse, cached, key);
                                return;
                            } catch (Exception e) {
                                wrappedResponse.sendError(HttpServletResponse.SC_CONFLICT, "Idempotent request conflict");
                                return;
                            }
                        }
                    }
                }
            }

            // This thread is executing the actual downstream request
            try {
                filterChain.doFilter(request, wrappedResponse);
                int status = wrappedResponse.getStatus();

                if (status >= 200 && status < 300) {
                    byte[] body = wrappedResponse.getContentAsByteArray();
                    String contentType = wrappedResponse.getContentType();
                    CachedResponse cached = new CachedResponse(status, contentType, body, Instant.now().plus(TTL));
                    newFuture.complete(cached);
                    log.info("Completed and cached idempotent operation for key [{}] with status {}", key, status);

                    if (responseMap.size() > 1000) {
                        evictExpired();
                    }
                } else {
                    // Non-2xx (4xx or 5xx): evict so client can legitimately retry
                    log.warn("Downstream returned non-2xx status {} for key [{}], evicting from idempotency map", status, key);
                    responseMap.remove(key, newFuture);
                    newFuture.complete(new CachedResponse(status, wrappedResponse.getContentType(), wrappedResponse.getContentAsByteArray(), Instant.now()));
                }
            } catch (Exception ex) {
                log.error("Exception during idempotent processing for key [{}], evicting key: {}", key, ex.getMessage());
                responseMap.remove(key, newFuture);
                newFuture.completeExceptionally(ex);
                throw ex;
            }
        } finally {
            wrappedResponse.copyBodyToResponse();
        }
    }

    private void writeCachedResponse(HttpServletResponse response, CachedResponse cached, String key) throws IOException {
        response.setStatus(cached.status());
        if (cached.contentType() != null) {
            response.setContentType(cached.contentType());
        }
        response.setHeader(IDEMPOTENCY_HEADER, key);
        response.setHeader("X-Cache-Lookup", "HIT");
        if (cached.body() != null && cached.body().length > 0) {
            response.getOutputStream().write(cached.body());
        }
    }

    public void clearCache() {
        responseMap.clear();
    }

    public int getCacheSize() {
        return responseMap.size();
    }

    private void evictExpired() {
        Instant now = Instant.now();
        responseMap.entrySet().removeIf(entry -> {
            CompletableFuture<CachedResponse> future = entry.getValue();
            if (future.isDone() && !future.isCompletedExceptionally()) {
                try {
                    CachedResponse cached = future.getNow(null);
                    return cached != null && cached.isExpired();
                } catch (Exception ignored) {
                    return true;
                }
            }
            return false;
        });
    }
}
