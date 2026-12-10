package com.codewalnut.bd.pulse;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The daily GCC Pulse sweep, before the team starts (ADR-0028). */
@Component
@ConditionalOnProperty(name = "app.pulse.sweep-enabled", havingValue = "true", matchIfMissing = true)
class PulseScheduler {

    private final PulseService pulse;
    private final com.codewalnut.bd.assist.PulseFinder finder;

    PulseScheduler(PulseService pulse, com.codewalnut.bd.assist.PulseFinder finder) {
        this.pulse = pulse;
        this.finder = finder;
    }

    @Scheduled(cron = "${app.pulse.cron:0 15 6 * * MON-FRI}", zone = "${app.gtn.zone:Asia/Kolkata}")
    void morning() {
        if (finder.enabled()) {
            pulse.sweep(null);
        }
    }
}
