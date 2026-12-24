package com.example.point.service;

import com.example.point.service.domain.GrantSource;
import com.example.point.service.domain.Points;
import java.time.LocalDate;

/** @param lastValidDate 最終有効日。null なら既定の期限を使う */
public record GrantCommand(String userId, Points amount, LocalDate lastValidDate, GrantSource source) {}
