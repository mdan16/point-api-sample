package com.example.point.config;

import com.example.point.service.RetentionPolicy;
import com.example.point.service.domain.ExpiryPolicy;
import com.example.point.service.domain.FefoAllocator;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 設定値をドメインの規則に変換して渡す。ドメインと Service は設定ファイルの形を知らない。 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PointProperties.class)
class PointConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ExpiryPolicy expiryPolicy(PointProperties properties) {
        return new ExpiryPolicy(properties.grantValidity(), properties.zone());
    }

    @Bean
    RetentionPolicy retentionPolicy(PointProperties properties) {
        return new RetentionPolicy(properties.reservationTtl(), properties.idempotencyRetention());
    }

    @Bean
    FefoAllocator fefoAllocator() {
        return new FefoAllocator();
    }
}
