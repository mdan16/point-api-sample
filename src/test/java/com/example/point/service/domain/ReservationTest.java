package com.example.point.service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("5.2 予約の状態遷移")
class ReservationTest {

    private static final Instant EXPIRES_AT = Instant.parse("2027-01-15T00:30:00Z");
    private static final Instant IN_TIME = EXPIRES_AT.minusSeconds(1);

    private final Reservation active = Reservation.start("u", 1, new Points(150), EXPIRES_AT);

    @Test
    void 予約は確定か解放のどちらかで終わる() {
        assertThat(active.capture(new Points(150), IN_TIME).status()).isEqualTo(ReservationStatus.CAPTURED);
        assertThat(active.release().status()).isEqualTo(ReservationStatus.RELEASED);
    }

    @Test
    void 終わった予約は確定も解放もできない() {
        for (Reservation closed : new Reservation[] {active.capture(new Points(1), IN_TIME), active.release()}) {
            assertCode(() -> closed.capture(new Points(1), IN_TIME), ErrorCode.RESERVATION_NOT_ACTIVE);
            assertCode(closed::release, ErrorCode.RESERVATION_NOT_ACTIVE);
        }
    }

    @Test
    void 期限を過ぎた予約は_自動解放の前でも確定できない() {
        assertCode(() -> active.capture(new Points(150), EXPIRES_AT), ErrorCode.RESERVATION_NOT_ACTIVE);
    }

    @Test
    void 予約額を超えて確定できない() {
        assertCode(() -> active.capture(new Points(151), IN_TIME), ErrorCode.CAPTURE_EXCEEDS_RESERVATION);
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(PointException.class).extracting("code").isEqualTo(code);
    }
}
