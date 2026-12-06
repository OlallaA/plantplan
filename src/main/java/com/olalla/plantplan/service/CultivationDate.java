package com.olalla.plantplan.service;

import java.time.LocalDate;
import java.time.ZoneId;

final class CultivationDate {
    private static final ZoneId LOCAL_ZONE = ZoneId.of("Europe/Madrid");

    private CultivationDate() {
    }

    static LocalDate today() {
        return LocalDate.now(LOCAL_ZONE);
    }
}
