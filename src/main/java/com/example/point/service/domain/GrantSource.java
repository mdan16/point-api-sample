package com.example.point.service.domain;

/** 付与の原因になった業務データ。同じ付与元からは 1 回しか付与しない（設計資料 6章）。 */
public record GrantSource(String type, String id) {}
