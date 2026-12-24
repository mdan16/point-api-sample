package com.example.point.service;

/** @param requestHash 同じキーが別の内容に使い回されたことを検出するための要約値 */
public record IdempotentRequest(String clientId, String key, String requestHash) {}
