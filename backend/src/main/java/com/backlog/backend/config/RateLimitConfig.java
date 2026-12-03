package com.backlog.backend.config;


import com.backlog.backend.filter.ApiRateLimitFilter;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.redisson.cas.RedissonBasedProxyManager;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;

import java.time.Duration;

@Configuration
public class RateLimitConfig {


    @Bean
    FilterRegistrationBean<ApiRateLimitFilter> apiRateLimitFilterRegistration(
            ApiRateLimitFilter apiRateLimitFilter
    ) {
        FilterRegistrationBean<ApiRateLimitFilter> registration =
                new FilterRegistrationBean<>(apiRateLimitFilter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public ProxyManager<String> proxyManager(RedissonClient redissonClient){
        if (!(redissonClient instanceof Redisson redisson)) {
            throw new IllegalStateException("Bucket4j requires the standard Redisson client implementation");
        }

        return RedissonBasedProxyManager
                .builderFor(redisson.getCommandExecutor())
                .withExpirationStrategy(
                        ExpirationAfterWriteStrategy
                                .basedOnTimeForRefillingBucketUpToMax(Duration.ofMinutes(5))
                )
                .build();
    }
}
