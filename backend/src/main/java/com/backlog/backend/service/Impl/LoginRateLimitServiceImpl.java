package com.backlog.backend.service.Impl;

import com.backlog.backend.service.LoginRateLimitService;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.Refill;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Locale;

@Service
public class LoginRateLimitServiceImpl implements LoginRateLimitService {

    private static final String LOGIN_RATE_PREFIX = "rate:login:";

    private final ProxyManager<String> proxyManager;
    private final long userCapacity;
    private final long ipCapacity;
    private final long userRefillTokens;
    private final long ipRefillTokens;
    private final Duration refillPeriod;

    public LoginRateLimitServiceImpl(
            ProxyManager<String> proxyManager,
            @Value("${app.rate-limit.login.user.capacity:5}") long userCapacity,
            @Value("${app.rate-limit.login.ip.capacity:20}") long ipCapacity,
            @Value("${app.rate-limit.login.user.refill-tokens:5}") long userRefillTokens,
            @Value("${app.rate-limit.login.ip.refill-tokens:20}") long ipRefillTokens,
            @Value("${app.rate-limit.login.refill-seconds:60}") long refillSeconds
    ) {
        this.proxyManager = proxyManager;
        this.userCapacity = userCapacity;
        this.ipCapacity = ipCapacity;
        this.userRefillTokens = userRefillTokens;
        this.ipRefillTokens = ipRefillTokens;
        this.refillPeriod = Duration.ofSeconds(refillSeconds);
    }

    private BucketConfiguration createConfiguration(long capacity, long refillTokens){
        Bandwidth limit = Bandwidth.classic(
                capacity,
                Refill.greedy(refillTokens, refillPeriod)
        );
        return BucketConfiguration.builder()
                .addLimit(limit)
                .build();
    }

    @Override
    public void checkAllowed(String username, String ipAddress) {
        BucketProxy userBucket = proxyManager.builder()
                .build(
                        userKey(username),
                        () -> createConfiguration(userCapacity, userRefillTokens)
                );

        BucketProxy ipBucket = proxyManager.builder()
                .build(
                        ipKey(ipAddress),
                        () -> createConfiguration(ipCapacity, ipRefillTokens)
                );

        boolean userAllowed = userBucket.tryConsume(1);
        boolean ipAllowed = ipBucket.tryConsume(1);

        if (!userAllowed || !ipAllowed) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Bạn đăng nhập quá nhiều lần, vui lòng thử lại sau"
            );
        }

    }

    // rate:login:user:alice
    //  rate:login:ip:127.0.0.1


    private String userKey(String username) {
        String value = username == null
                ? "unknown"
                : username.trim().toLowerCase(Locale.ROOT);
        return LOGIN_RATE_PREFIX + "user:" + value;
    }

    private String ipKey(String ipAddress) {
        String value = ipAddress == null || ipAddress.isBlank()
                ? "unknown"
                : ipAddress;
        return LOGIN_RATE_PREFIX + "ip:" + value;
    }
}
