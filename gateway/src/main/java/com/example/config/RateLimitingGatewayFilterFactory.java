package com.example.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * **RateLimitingGatewayFilterFactory**
 * * Simple in-memory rate limiter implemented as a Spring Cloud Gateway Filter Factory.
 * It uses the Fixed Window counter algorithm to limit the number of requests
 * an IP address can make within a defined time window.
 * * This filter must be configured in the Spring Cloud Gateway routes configuration.
 */
@Component
public class RateLimitingGatewayFilterFactory extends AbstractGatewayFilterFactory<RateLimitingGatewayFilterFactory.Config> {

    private static final Logger logger = LoggerFactory.getLogger(RateLimitingGatewayFilterFactory.class);

    /**
     * In-memory storage (Fixed Window Map) for tracking rate limit status for each IP address.
     * Key: Client IP address (String)
     * Value: RateLimitInfo object containing the window start time and request count.
     */
    private final Map<String, RateLimitInfo> rateLimitMap = new ConcurrentHashMap<>();

    public RateLimitingGatewayFilterFactory() {
        super(Config.class);
    }

    /**
     * Applies the rate limiting logic to the incoming request.
     *
     * @param config The configuration object (currently empty/placeholder).
     * @return The GatewayFilter instance to be executed for the route.
     */
    @Override
    public GatewayFilter apply(Config config) {
        return (exchange, chain) -> {
            // Note: In a real-world scenario, getting the IP might be more complex
            // if you are behind a load balancer (e.g., checking X-Forwarded-For header)
            String clientIp = exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();

            RateLimitInfo info = rateLimitMap.computeIfAbsent(clientIp, k -> new RateLimitInfo());

            if (info.allowRequest()) {
                logger.info("Request allowed for IP: {} (count: {})", clientIp, info.requestCount);
                return chain.filter(exchange);
            } else {
                logger.warn("Rate limit exceeded for IP: {}", clientIp);
                exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
                return exchange.getResponse().setComplete();
            }
        };
    }

    private static class RateLimitInfo {
        // These should ideally be in the Config class and passed in via YAML
        private static final int MAX_REQUESTS = 10;
        private static final long WINDOW_MS = 60000; // 1 minute

        private long windowStart = Instant.now().toEpochMilli();
        private int requestCount = 0;

        /**
         * Checks if a request is allowed and increments the counter if within the limit.
         * The method is synchronized to ensure thread-safe state updates (requestCount and windowStart).
         * * @return true if the request is within the limit, false otherwise.
         */
        synchronized boolean allowRequest() {
            long now = Instant.now().toEpochMilli();

            if (now - windowStart > WINDOW_MS) {
                // Reset window
                windowStart = now;
                requestCount = 0;
            }

            if (requestCount < MAX_REQUESTS) {
                requestCount++;
                return true;
            }

            return false;
        }
    }

    /**
     * Configuration class required by AbstractGatewayFilterFactory.
     * This class is currently empty, meaning the rate limit parameters are hardcoded
     * in the RateLimitInfo class and cannot be configured per route via YAML/properties.
     */
    public static class Config {
        // You could add fields here like:
        // private int maxRequests;
        // private long windowMs;
        // ... and then use them in the apply() method.
    }
}