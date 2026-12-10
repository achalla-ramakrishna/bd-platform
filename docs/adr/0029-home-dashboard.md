# ADR-0029: Home: a dashboard that starts the BD day, with real numbers and an AI read of them

- Status: Accepted
- Date: 2026-12-10

## Context

The founder, or whoever runs business development, opens BeeDi in the morning and should see in one screen how
business development is going, what needs them today, and what is happening in the GCC world, in a way that makes
them want to start. Today that is spread over Walnut, Replies, Prospecting, GTN, Calls, Pipeline and the new GCC Pulse.

## Decision

1. **Home is the landing page** (`/`), first in the menu, for everyone. People who can manage the team (Leadership, BD
   leads, Admins) see the team's numbers by default and can switch to their own; everyone else sees their own.
2. **Numbers from our records, never made up**, for the last 7 days against the 7 before:
   - pipeline: open opportunities, their value and weighted value; new leads; deals won this quarter;
   - activity: touches (logged activities and GTN messages), replies, meetings booked; a 14-day chart; the streak of
     working days with at least one touch;
   - waiting today: replies to confirm, overdue next steps, GTN contacts due, today's prospecting queue, calls in the
     next 7 days;
   - the funnel by stage, leads by source (ADR-0027), and deals at risk (open, no touch for 14 days).
3. **An AI read, once a day.** One Claude call (no tools) turns those numbers, and the newest GCC Pulse items, into a
   one-line headline, three insights (a win, a risk, an opportunity or a trend), and three moves for today, each
   linking to the BeeDi page where it is done. It may only state numbers it was given, links come from a fixed list
   of BeeDi pages, and the tone is encouraging and specific. It is kept per person and scope for the day; "Refresh"
   writes it again, at most 5 times a day per person. Without the agent, the moves come from rules (replies first,
   then calls, overdue steps, the queue, GTN).
4. **GCC Pulse on Home**: the newest items and the next events (ADR-0028).
5. **Where it lives**: a `home` module that reads the other modules' tables for counts and uses `pulse` and the
   `InsightWriter` agent in `assist`; nothing depends on it. The day's read is stored in `home_brief` (V29).

## Consequences

- One morning screen; the other pages stay where the work is done.
- The AI read costs one small call per person per day.
