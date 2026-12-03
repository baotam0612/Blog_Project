package com.backlog.backend.filter;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.Refill;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

//Redis-backed token bucket
@Component
public class ApiRateLimitFilter extends OncePerRequestFilter {

    private static final String API_PREFIX = "/api/";
    private static final String LOGIN_PATH = "/api/v1/auth/token";

    private final ProxyManager<String> proxyManager;
    private final long readCapacity;
    private final long readRefillTokens;
    private final long writeCapacity;
    private final long writeRefillTokens;
    private final Duration refillPeriod;

    public ApiRateLimitFilter(
            ProxyManager<String> proxyManager,
            @Value("${app.rate-limit.api.read.capacity:100}") long readCapacity,
            @Value("${app.rate-limit.api.read.refill-tokens:100}") long readRefillTokens,
            @Value("${app.rate-limit.api.write.capacity:30}") long writeCapacity,
            @Value("${app.rate-limit.api.write.refill-tokens:30}") long writeRefillTokens,
            @Value("${app.rate-limit.api.refill-seconds:60}") long refillSeconds
    ) {
        this.proxyManager = proxyManager;
        this.readCapacity = readCapacity;
        this.readRefillTokens = readRefillTokens;
        this.writeCapacity = writeCapacity;
        this.writeRefillTokens = writeRefillTokens;
        this.refillPeriod = Duration.ofSeconds(refillSeconds);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return HttpMethod.OPTIONS.matches(request.getMethod())
                || !request.getRequestURI().startsWith(API_PREFIX)
                || LOGIN_PATH.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        RateLimit limit = isReadRequest(request) ? readLimit() : writeLimit();
        String key = "rate:api:" + limit.name() + ":" + clientKey(request);
        BucketProxy bucket = proxyManager.builder().build(
                key,
                () -> createConfiguration(limit.capacity(), limit.refillTokens())
        );
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

        response.setHeader("X-RateLimit-Remaining", String.valueOf(probe.getRemainingTokens()));
        if (!probe.isConsumed()) {
            long retryAfterSeconds = Math.max(1, (long) Math.ceil(probe.getNanosToWaitForRefill() / 1_000_000_000.0));
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"status\":429,\"message\":\"Bạn gửi yêu cầu quá nhanh, vui lòng thử lại sau\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isReadRequest(HttpServletRequest request) {
        return HttpMethod.GET.matches(request.getMethod()) || HttpMethod.HEAD.matches(request.getMethod());
    }

    private RateLimit readLimit() {
        return new RateLimit("read", readCapacity, readRefillTokens);
    }

    private RateLimit writeLimit() {
        return new RateLimit("write", writeCapacity, writeRefillTokens);
    }

    private BucketConfiguration createConfiguration(long capacity, long refillTokens) {
        Bandwidth bandwidth = Bandwidth.classic(capacity, Refill.greedy(refillTokens, refillPeriod));
        return BucketConfiguration.builder().addLimit(bandwidth).build();
    }

    private String clientKey(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            return "user:" + authentication.getName();
        }
        return "ip:" + request.getRemoteAddr();
    }

    private record RateLimit(String name, long capacity, long refillTokens) {
    }
}
