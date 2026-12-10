package com.codewalnut.bd.leads;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.codewalnut.bd.admin.CurrentUserProvider;

/** New lead (ADR-0027). */
@RestController
@RequestMapping("/api/v1/leads")
class LeadController {

    record Source(String source, String detail) {}

    private final LeadService leads;
    private final CurrentUserProvider currentUser;

    LeadController(LeadService leads, CurrentUserProvider currentUser) {
        this.leads = leads;
        this.currentUser = currentUser;
    }

    /** What BeeDi already has for this company, domain and person. */
    @GetMapping("/match")
    LeadService.Match match(@RequestParam(required = false) String company, @RequestParam(required = false) String domain,
                            @RequestParam(required = false) String person) {
        currentUser.get();
        return leads.match(company, domain, person);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    LeadService.Created create(@RequestBody LeadService.NewLead in) {
        return leads.create(in, currentUser.get());
    }

    /** Where an existing opportunity's lead came from. */
    @PutMapping("/source/{opportunityId}")
    void source(@PathVariable long opportunityId, @RequestBody Source in) {
        leads.source(opportunityId, in.source(), in.detail(), currentUser.get());
    }
}
