package com.example.point.config;

import java.time.Duration;
import java.time.Period;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 設計資料 13章で決めた値。 */
@ConfigurationProperties("point")
public record PointProperties(
        ZoneId zone, Period grantValidity, Duration reservationTtl, Duration idempotencyRetention) {}
