package com.example.point.service.domain;

import java.time.Instant;

/** これから作るロット。残高は付与の記帳によって増えるため、ここでは持たない。 */
public record NewLot(String userId, Points granted, Instant expiresAt, GrantSource source) {}
