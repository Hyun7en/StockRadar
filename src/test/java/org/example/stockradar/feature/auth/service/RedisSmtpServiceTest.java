package org.example.stockradar.feature.auth.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RedisSmtpServiceTest {

    private final SmtpMailService smtpMailService = mock(SmtpMailService.class);
    @SuppressWarnings("unchecked")
    private final RedisTemplate<String, String> redisTemplate = mock(RedisTemplate.class);

    @BeforeEach
    void redisDown() {
        RedisConnectionFactory factory = mock(RedisConnectionFactory.class);
        when(redisTemplate.getConnectionFactory()).thenReturn(factory);
        when(factory.getConnection()).thenThrow(new RedisConnectionFailureException("down"));
    }

    @Test
    void 관리자_주소가_없으면_장애_메일을_보내지_않는다() {
        RedisSmtpService service = new RedisSmtpService(redisTemplate, smtpMailService, "");

        assertThat(service.checkRedisConnection()).isFalse();
        verifyNoInteractions(smtpMailService);
    }

    @Test
    void 장애_메일은_설정한_관리자_주소로만_보낸다() {
        RedisSmtpService service = new RedisSmtpService(redisTemplate, smtpMailService, "ops@example.com");

        assertThat(service.checkRedisConnection()).isFalse();
        verify(smtpMailService).sendMail(eq("ops@example.com"), anyString(), anyString());
        verifyNoMoreInteractions(smtpMailService);
    }
}
