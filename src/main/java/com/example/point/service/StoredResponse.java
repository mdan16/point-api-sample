package com.example.point.service;

/** 再送時にそのまま返すレスポンス。 @param body JSON */
public record StoredResponse(int status, String body) {}
