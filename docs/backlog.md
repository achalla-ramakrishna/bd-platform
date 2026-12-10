# Backlog

Features agreed in the BD working session of 2026-11-10, in build order. Each
item gets a short design in `docs/` (scope, data, screens) that is agreed
before it is built, as `CLAUDE.md` asks. Status: Proposed, Agreed, Built.

The strategy behind them: **go to network, not go to market.** Turn strangers
into connections, give them value, stay in their minds, then ask for a chance.
Within GCCs, aim at young (formed in the last two years), growing centres,
favour micro and mid-size ones, stay within React, Java and AI enablement, and
lead with travel and logistics, and banking (especially lending and
mortgages), where we already have delivery references.

## 1. Accounts: targeting columns, filters and scoring (Built)

- Columns: year formed, employees (exact count, or the band), open
  engineering roles with the date counted and where.
- Filters: city, formed in the last 2 or 5 years, size band (micro under 500
  up to 5,000+), industry, tech stack (Java, React).
- Sorts: best fit, newest GCC first, smallest first, most open roles, name.
- Fit score: +10 for a centre formed in the last 2 years (configurable);
  contact and engagement points drop from 15 to 10 so the defaults still add
  up to 100. Size uses the exact count when no band is recorded.
- Filled by: the account page (Edit profile), the accounts spreadsheet
  (optional columns `employee_count`, `open_roles`, `open_roles_as_of`,
  `open_roles_source`), or research uploads (`accountFacts`).
- Design notes: blank spreadsheet cells and missing research fields keep the
  stored value; the edit form can clear a field. Open roles are counted by a
  person or from public pages, never by automated scraping of job boards
  (ADR-0005 applies to job boards as it does to LinkedIn).

## 2. Strategy page (Built)

The agreed strategy in one page, first in the menu, so nobody has to look
elsewhere. Written in Markdown with a live preview; everyone reads it,
leadership and admins edit it. Every save is kept as a version with an
optional change note; the history shows who changed what, any version can be
viewed or used as the starting point for an edit, and a save based on an
out-of-date version is refused rather than overwriting someone else's change.
The starting text comes from the 2026-11-10 session; client names are added
in the app, not in the repository.

## 3. Conversations (Built)

A conversation is a thread with one person at an account (a contact, or just a
typed name when they are not a contact yet): a topic, an owner, a status
(started, replied, meeting booked, opportunity, gone quiet, closed), the next
step with its due date, and an optional linked opportunity.

- Started with its first touch; each later update is an activity in the
  existing activity log (so account activity and the fit score keep working),
  and moves the status (a reply, a meeting or "not interested" set it unless
  chosen by hand) and the next step.
- The Conversations page opens on what is due within 7 days, with cards for
  overdue next steps, due this week, open conversations, meetings booked,
  conversations that became opportunities and those started in the last 30
  days; filters for status, "mine only" and search.
- A conversation page shows every update, adds new ones, marks the
  conversation gone quiet, closed or reopened, and links an opportunity at the
  same account (which sets the status to Opportunity).
- Each account page lists its conversations and can start one.
- A next step needs a date so it shows in the due list. Saves based on an
  out-of-date copy are refused. Pipeline roles write; everyone reads.

## 4. Connections (Built)

People the team personally knows, in one shared list:

- Name, company, role, city, LinkedIn profile link and email, typed in by
  hand (nothing is read from LinkedIn, ADR-0005).
- Who knows them: each team member who does, how well (close, know well,
  acquaintance), how, and since when. A second person who knows someone adds
  themselves ("I know them too") instead of creating a duplicate; the
  connection is removed when the last person who knows them leaves it.
- An optional target account, marked "works there" or "can introduce us".
  Account pages show these as warm paths.
- From a connection: start a conversation at the linked account, or, for
  someone who works there, make a contact (source "Connection of ...").
- The page shows connections, known by me, warm paths into accounts, added
  in 30 days and added this week against last week, with filters for
  linked, closeness and "known by me". The weekly counts for the last 12
  weeks are in the API for the heatmap (item 7).
- The `connection` and `connection_knower` tables (V11) replace the unused
  `warm_path` table from V2.

## 5. Improvement areas (Built)

The tool is the source of improvement knowledge. A board of cards with four
columns (Suggested, Approved, In progress, Done) and a collapsed Declined
list.

- Anyone signed in suggests a card: a title and "what and why" in Markdown.
  The person who suggested it can edit it until it is decided.
- Leadership and admins approve, decline (with a reason the suggester sees),
  start building, mark done (with an optional link to the change that
  delivered it) or send a card back. Only sensible moves are allowed.
- Approved cards form the build queue: each gets a place at the end, and
  approvers move them up or down. `GET /api/v1/improvements?status=APPROVED`
  returns the queue in order, which is what a coding assistant picks the next
  change from.
- Saves based on an out-of-date copy are refused (V12 `improvement`).

## 6. Conferences and events (Built)

A radar of webinars, roundtables, meetups and conferences (V13 `bd_event`):

- Each event has its kind, dates, city or online, link, organiser, our role
  (watching, signed up, attending, presenting, stall, organising), notes on
  why we go and, afterwards, how it went. Our own AI roundtable for
  engineering leaders is an event we organise.
- Anyone can say "I'm going" (or "I went"); pipeline roles add and edit
  events.
- People met: from an event page, log a conversation (account first, channel
  Event, linked to the event) or add a connection (marked "met at"). The
  event page lists both, and conversations and connections link back.
- The page shows upcoming, past or all events, filters by role, kind and
  "I'm going", and cards for the next 30 days, events where we present,
  organise or have a stall, this quarter, and people met in the last 90
  days.

## 7. Activity heatmap (Built)

A GitHub-style grid with one square per day for the last 12, 26 or 52 weeks,
for the whole team or one person:

- A day counts every logged touch (including conversation updates), every
  new connection (for the team, the first day anyone connected) and every
  event someone from the team went to. Meetings and conversations started
  show in the breakdown.
- Fixed levels (1, 2 to 3, 4 to 6, 7 or more a day), so the grid darkens as
  the team does more over the months rather than relative to its busiest
  day. One green ramp, checked with the palette validator against the light
  and dark surfaces; empty days use the neutral line colour.
- Hover shows the day's count and breakdown; clicking a day (or moving with
  the arrow keys) lists what happened with links. Cards show this week
  against last week, active days in the last 30, the best week and the
  period total. "Show as a table" gives the same data week by week.
- LinkedIn posts are not counted: nothing is read from LinkedIn (ADR-0005).
  Log a post as an activity if it should count.

## 8. Leader interviews (Built)

"I'm reaching out to interview you and publish it where AI engineering
leaders are featured", not "can I supply you engineers" (V14 `interview`):

- Each interview: the leader, their title and company, an optional account,
  the topic, the format (blog, podcast, video, LinkedIn article), an owner and
  notes.
- Stages: idea, asked, agreed, booked, recorded, published, one step at a
  time (forward or back), or declined before recording (and back to idea).
  The asked, booked, recorded and published dates are kept; booking needs
  the date and publishing needs the link.
- The page shows interviews not yet published (or all, or one stage), "mine
  only", and cards for in progress, booked in the next 30 days, recorded but
  not published and published this quarter.
- Recording and publishing an interview count on the activity heatmap.

## 9. Log with AI (Built)

A chat where people type what they did or paste screenshots of a thread
(ADR-0013):

- Claude reads who it was with, the channel, date, summary, outcome and next
  step. The page matches it to open conversations, connections and accounts.
- Editable cards offer to update the conversation, start one, or add or update
  the connection. Nothing is saved until the person presses the button.
- Up to 4 screenshots per message, pasted, dropped or chosen. Nothing from the
  chat is stored; the app reads nothing from LinkedIn.
- Linked from the Conversations and Connections pages.
- Voice: press Speak and say what happened; the browser turns it into text to
  check and send (also on Walnut).
- Photos (ADR-0014): when a screenshot shows the person's profile photo, the
  card crops it (drag to adjust) and saves it with the connection if ticked.
  Photos can also be added, changed or removed on the connection page.
- Conferences and leader interviews too: an event page, a registration or a
  note adds or updates the conference (and "I'm going"); a note about a
  leader interview adds it or moves it to the stage reached.
- Accounts and opportunities too: a news item or careers page adds the centre
  or updates its facts; a client's request adds an opportunity at the account
  or updates and moves an open one (stage rules still apply).
- A LinkedIn invitation that is not yet accepted is logged as a conversation
  (connection request, no reply yet); add the connection once they accept.

## 10. Walnut, the BD agent (Built)

An agent that works with every Admin (ADR-0015):

- Each weekday at 08:30 IST, a plan per person in the app and by email:
  follow-ups, the next life-cycle step for each conversation (request sent,
  connected and needs a first message, nudge, book a meeting, record the
  opportunity), the top 5 accounts to approach and who to connect with, deals
  and what they are missing, events, interviews, the team's week and
  questions. Fridays add a week review.
- A chat: tell Walnut what happened or ask what to do; it drafts messages and
  proposes updates (next step, log a touch) that you apply with one click.
- Nothing is saved or sent without a click; nothing automates LinkedIn.

## 11. Opportunities and fulfilment (Built)

Realising the business, not only winning it (ADR-0016):

- An Opportunities menu: every opportunity by account with its requirements
  and how far each is from being filled; a Fulfilment view of requirements
  not yet filled with the next thing to do.
- New requirement: add it to an open opportunity at the account or start one.
- Candidates per requirement, from the bench or external (with a source):
  Proposed → Profile shared → Client interview → Selected → Onboarding →
  Started, or Rejected or Withdrawn; consent before a profile is shared.
- Walnut's morning plan (and email) reminds about each step.

## 12. GTN, Go To Network (Built: phases 1 to 4)

Work our existing network through a fixed pipeline (Initiate → Responded →
Intro made → Call scheduled → Warm commitment → Monthly beep), with a Why?
diagnosis and capped nudges for people who go quiet, and a tracked profile
page with video. Gap analysis, design decisions and the phased plan are in
[gtn-plan.md](gtn-plan.md). Phase 1 (ADR-0017, ADR-0018) is built: WhatsApp
number and source tag on connections; CSV import (our template or LinkedIn's
own export) with de-duplication; one track per person with the stage rules,
history, Why? diagnosis, spaced and capped nudges, monthly beeps and a daily
sweep; templates with merge fields; Today with the suggested message and
one-click WhatsApp / LinkedIn / Gmail; the board and list; GTN in Walnut's
brief and the heatmap. Phase 2 (ADR-0019) is built: each team member's
profile page (video with captions, intro, proof points, book / WhatsApp /
"Interested"), one tracked link per person through `{profile_link}`, visits
and video progress on the timeline, "ask now" in Today with an email to the
owner, and the GTN dashboard. Phase 3 (ADR-0020) is built: each person
connects their own Google account; "Send from Gmail" sends and logs in one
step, in one thread per person; replies in those threads are found every 10
minutes and confirmed in Today; people book the owner's free times on the
profile page, which creates the Google Calendar event with a Meet link and
moves them to Call scheduled; after the call time Today asks how it went.
Phase 4 (ADR-0021) is built: the owner (or a GTN manager: Leadership, BD
lead, Admin) works each contact and everyone else reads; contacts are handed
over one at a time, several from the list, or all of someone's by a manager,
with a timeline entry and an email to the new owner; Today shows mine,
everyone's or a teammate's; a Team tab and the dashboard show each owner's
numbers, beeps sent on time and nudges per Why? reason; Walnut's brief names
teammates with overdue GTN actions. Not built: a WhatsApp digest (needs the
WhatsApp Business API).

## 13. What's new (Built)

A menu item (Platform → What's new) listing every change people will notice,
newest first, with how to try it and a link. The menu shows how many entries
this browser hasn't seen; opening the page marks them seen. Entries live in
`frontend/src/whatsNew.ts` and are added with each change (CLAUDE.md).

## 14. BD agent (Steps 1 to 5 built; step 6 proposed)

A workflow of small agents that do the thinking a BD person does, while people
send every message (ADR-0022, `docs/bd-agent-plan.md`). Step 1, the research
agent, is built: a brief on a contact or connection from the public web (never
LinkedIn) and our records, with why now, the angle, a draft connection note and
a 0 to 100 score. Step 2, the daily prospecting queue (ADR-0023), is built:
each weekday morning the best-scored people each BD person can approach, with
the note drafted; sending starts a conversation or a GTN track. Step 3, the
reply agent (ADR-0024), is built: Gmail replies on GTN and pasted replies are
sorted with a draft answer; the owner confirms on the Replies page; "stop
contacting me" opts the person out at once. Step 4, email sequences
(ADR-0025), is built with sending switched off: the agent writes a contact's
emails from a team template, the owner approves once, and the app sends from
their Gmail within caps, with one-click unsubscribe, stopping on a reply.
**Before switching sending on**: a legal review (ADR-0025). Step 5, the ops agent
(ADR-0026), is built: a booked call gets a call-prep brief and a draft
opportunity, created in one click (Network → Calls). Next: evals and measured
autonomy (step 6).

## 15. New lead, GCC Pulse and Home (Built)

- **New lead** (ADR-0027): one form from a lead to an account, contact, opportunity and conversation; matches what we
  already have and attaches to an open opportunity; records the lead source.
- **GCC Pulse** (ADR-0028): GCC news and events from public sources every weekday morning, and posts people share.
- **Home** (ADR-0029): the landing page: real numbers, an AI read, today's moves, trends, deals going quiet, lead
  sources and GCC Pulse.

Next, from the lead-to-customer plan: a qualification card on deals, win/loss reasons and a conversion report, one
Today inbox, global search and a simpler menu; then an AI proposal draft and a vendor onboarding checklist.

## Outside the platform

- Vendor kit: one-page company write-up, 3 to 5 case studies, engagement
  models, sample profiles, references, rate card and proposal template.
- Move the repository to the CodeWalnut GitHub organisation.
- Bulk "research next 10 or 25" once a valid Anthropic API key is set.
