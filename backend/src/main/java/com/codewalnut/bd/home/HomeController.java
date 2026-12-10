package com.codewalnut.bd.home;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.codewalnut.bd.admin.CurrentUserProvider;

/** Home (ADR-0029): the morning dashboard. */
@RestController
@RequestMapping("/api/v1/home")
class HomeController {

    private final HomeService home;
    private final CurrentUserProvider currentUser;

    HomeController(HomeService home, CurrentUserProvider currentUser) {
        this.home = home;
        this.currentUser = currentUser;
    }

    /** {@code scope}: TEAM (managers' default) or MINE. */
    @GetMapping
    HomeService.Dashboard dashboard(@RequestParam(required = false) String scope) {
        return home.dashboard(currentUser.get(), scope, false);
    }

    /** Write the morning read again (a few times a day). */
    @PostMapping("/refresh")
    HomeService.Dashboard refresh(@RequestParam(required = false) String scope) {
        return home.dashboard(currentUser.get(), scope, true);
    }
}
