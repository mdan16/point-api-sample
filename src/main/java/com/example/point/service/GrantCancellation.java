package com.example.point.service;

import com.example.point.service.domain.Points;

/**
 * 付与取消の結果（設計資料 8章）。
 *
 * @param shortfall 利用済みか予約中のため取り消せなかった額。返金から差し引くかは注文側が決める
 */
public record GrantCancellation(long grantId, Points cancelled, Points shortfall) {}
