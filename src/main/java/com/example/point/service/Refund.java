package com.example.point.service;

import com.example.point.service.domain.Points;

public record Refund(long transactionId, long captureTransactionId, Points amount) {}
