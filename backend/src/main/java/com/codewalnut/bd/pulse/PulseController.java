package com.codewalnut.bd.pulse;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.codewalnut.bd.admin.CurrentUserProvider;

/** GCC Pulse (ADR-0028). Everyone reads; pipeline roles share and refresh; leads hide. */
@RestController
@RequestMapping("/api/v1/pulse")
class PulseController {

    private final PulseService pulse;
    private final CurrentUserProvider currentUser;

    PulseController(PulseService pulse, CurrentUserProvider currentUser) {
        this.pulse = pulse;
        this.currentUser = currentUser;
    }

    @GetMapping
    PulseService.Feed feed(@RequestParam(required = false) String kind, @RequestParam(required = false) String city,
                           @RequestParam(defaultValue = "30") int days) {
        currentUser.get();
        return pulse.feed(kind, city, days);
    }

    @PostMapping("/share")
    @ResponseStatus(HttpStatus.CREATED)
    PulseService.Item share(@RequestBody PulseService.Share in) {
        return pulse.share(in, currentUser.get());
    }

    @PostMapping("/refresh")
    PulseService.SweepResult refresh() {
        return pulse.sweep(currentUser.get());
    }

    @DeleteMapping("/{id}")
    void hide(@PathVariable long id) {
        pulse.hide(id, currentUser.get());
    }
}
