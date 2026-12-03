package com.backlog.backend.service.Impl;

import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.distributed.proxy.RemoteBucketBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LoginRateLimitServiceImplTest {

    private final ProxyManager<String> proxyManager = mock(ProxyManager.class);
    private final RemoteBucketBuilder<String> builder = mock(RemoteBucketBuilder.class);
    private final BucketProxy userBucket = mock(BucketProxy.class);
    private final BucketProxy ipBucket = mock(BucketProxy.class);
    private final LoginRateLimitServiceImpl service =
            new LoginRateLimitServiceImpl(proxyManager, 5, 20, 5, 20, 60);

    @Test
    void allowsLoginWhenBothLimitsHavePermits() {
        configureBuckets(true, true);

        assertDoesNotThrow(() -> service.checkAllowed("Alice", "127.0.0.1"));
    }

    @Test
    void rejectsLoginWhenUserLimitIsExhausted() {
        configureBuckets(false, true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.checkAllowed("Alice", "127.0.0.1")
        );
        assertEquals(429, exception.getStatusCode().value());
    }

    private void configureBuckets(boolean userAllowed, boolean ipAllowed) {
        when(proxyManager.builder()).thenReturn(builder);
        when(builder.build(
                org.mockito.ArgumentMatchers.eq("rate:login:user:alice"),
                org.mockito.ArgumentMatchers.<Supplier<BucketConfiguration>>any()
        )).thenReturn(userBucket);
        when(builder.build(
                org.mockito.ArgumentMatchers.eq("rate:login:ip:127.0.0.1"),
                org.mockito.ArgumentMatchers.<Supplier<BucketConfiguration>>any()
        )).thenReturn(ipBucket);
        when(userBucket.tryConsume(1)).thenReturn(userAllowed);
        when(ipBucket.tryConsume(1)).thenReturn(ipAllowed);
    }
}
