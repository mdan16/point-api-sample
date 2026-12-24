package com.example.point.service.domain;

/** 台帳の明細 1 行。移動元は負、移動先は正（設計資料 3章「符号について」）。 */
public record Entry(long lotId, Account account, long amount) {}
