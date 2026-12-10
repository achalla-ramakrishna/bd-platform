# ADR-0028: GCC Pulse: a daily feed of GCC news and events from public sources, plus posts people share

- Status: Accepted
- Date: 2026-12-10

## Context

The person running business development wants to start the day knowing what is happening in the GCC world: new
centres opening in a city, expansions, leadership moves, hiring pushes and events. Much of this is posted on LinkedIn,
which BeeDi must never read automatically (ADR-0005, BR-BD-03). The same news is usually also on news sites, company
press pages, industry bodies and event sites.

## Decision

1. **A daily sweep from the public web.** Each weekday at 06:15 IST one research call (web search, `linkedin.com`
   blocked, up to 8 searches) looks for the last week's GCC news in the cities we sell in (`app.pulse.cities`, default
   Bengaluru, Hyderabad, Pune, Chennai, Delhi NCR, Mumbai) and GCC events in the next 60 days. A second call turns the
   notes into items. **An item is kept only if its web address was among the search results**, so the feed never shows
   a link the model made up. "Refresh now" runs the same sweep, at most 3 times a day across the team.
2. **What an item holds**: its kind (new centre, expansion, leadership move, hiring, event, partnership or funding,
   other), title, two-line summary, company, city, date (or the event's date), source link and site, and one line on
   **why it matters to us**. Items are de-duplicated by link and by title.
3. **People share what they see**, LinkedIn posts included: paste the text (and the link) on the Pulse page. The agent
   reads only the pasted text, never the link, and files it as an item marked "shared by". Without the agent, the
   person fills the fields.
4. **Linked to our accounts.** An item whose company matches an account shows it, so "Open the account" is one click;
   otherwise "Add as a lead" opens New lead (ADR-0027) with the company and city filled in. Events offer "Add to
   Conferences".
5. **Cost**: about one sweep a day (two Claude calls and up to 8 web searches), on the model in `CLAUDE_MODEL`.
6. **Where it lives**: the agent in `assist` (`PulseFinder`), the feed in a new `pulse` module (V28 `pulse_item`).

## Consequences

- The feed is as current as public sources; LinkedIn-only news arrives when someone shares it.
- Facts in summaries come from the model's reading of a page: each item links its source for checking.
