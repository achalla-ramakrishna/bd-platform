# ADR-0027: New lead: one form from a lead to an opportunity, matched to what we already have

- Status: Accepted
- Date: 2026-12-10

## Context

A lead arrived from a large retailer by email. Turning it into tracked work meant creating an account, a contact, a
conversation and an opportunity on four pages, and nothing recorded where the lead came from. Leads often concern a
company, person or deal we already know, and duplicates hide the history.

## Decision

1. **One "New lead" form** (pipeline roles): the company, the person, what they need, and where the lead came from.
   "Paste the email or message" fills the form with Log with AI (ADR-0013): nothing is saved until the person submits.
2. **Match before creating.** As the company and person are typed, BeeDi shows matching accounts, their open
   opportunities and matching contacts. The person chooses: **attach to an existing opportunity**, **add a new
   opportunity at an existing account**, or **create the account**. A contact with the same name at the account is
   reused.
3. **What is created.** The account and contact if new; an opportunity at the first stage (Lead) unless one was chosen;
   a conversation with the lead's text as its first touch, linked to the opportunity, with the next step "Reply to the
   lead" due tomorrow, so the reminders take over.
4. **Lead source** on every opportunity (V27): inbound, referral, LinkedIn, event, our network (GTN), prospecting, email
   sequence, partner, other, plus a free-text detail (who referred them, which event). New leads must give it; older
   opportunities stay empty. It feeds the conversion report (planned) and the Home dashboard (ADR-0029).
5. **Where it lives**: a new `leads` module that uses `accounts`, `contacts`, `opportunities` and `engagement` through
   their public classes; nothing depends on it (ADR-0003).

## Consequences

- Inbound leads are in the pipeline within a minute, with their source.
- Matching is by name, domain and city; a person still confirms, so near-duplicates are caught by eye, not merged
  automatically.
