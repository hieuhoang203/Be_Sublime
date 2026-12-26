package com.example.be_sublime.config.redis;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class RedisConfig {

    private final RedisProperties properties;

    @Bean
    @Primary
    public LettuceConnectionFactory redisConnectionFactory() {
        RedisProperties.ParsedEndpoint ep = properties.resolveEndpoint();

        RedisStandaloneConfiguration standalone = new RedisStandaloneConfiguration(ep.host(), ep.port());
        if (ep.username() != null && !ep.username().isBlank()) {
            standalone.setUsername(ep.username());
        }
        if (ep.password() != null && !ep.password().isBlank()) {
            standalone.setPassword(RedisPassword.of(ep.password()));
        }

        SocketOptions socketOptions = SocketOptions.builder()
                .connectTimeout(Duration.ofMillis(properties.getConnectTimeoutMs()))
                .keepAlive(true)
                .build();

        ClientOptions clientOptions = ClientOptions.builder()
                .socketOptions(socketOptions)
                .autoReconnect(true)
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .build();

        LettuceClientConfiguration.LettuceClientConfigurationBuilder clientBuilder =
                LettuceClientConfiguration.builder()
                        .clientOptions(clientOptions)
                        .commandTimeout(Duration.ofMillis(properties.getCommandTimeoutMs()));

        if (ep.ssl()) {
            clientBuilder.useSsl().disablePeerVerification();
        }

        LettuceConnectionFactory factory = new LettuceConnectionFactory(standalone, clientBuilder.build());
        factory.setValidateConnection(false);
        log.info("Configured Lettuce Redis connection -> {}://{}:{} (TLS={})",
                ep.ssl() ? "rediss" : "redis", ep.host(), ep.port(), ep.ssl());
        return factory;
    }

    @Bean
    @Primary
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }

}
