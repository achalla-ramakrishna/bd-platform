package com.codewalnut.bd.home;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.codewalnut.bd.assist.InsightWriter;
import com.codewalnut.bd.pulse.PulseService;
import com.codewalnut.bd.shared.CurrentUser;
import com.codewalnut.bd.shared.Role;
import com.codewalnut.bd.shared.RuleViolationException;

import tools.jackson.databind.json.JsonMapper;

/**
 * Home (ADR-0029): the morning dashboard. Numbers come only from our records; the AI read turns them into a headline,
 * insights and today's moves, once a day per person and scope, with rules when the agent is off.
 */
@Service
public class HomeService {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(HomeService.class);
    static final int REFRESH_PER_DAY = 5;
    static final int AT_RISK_DAYS = 14;

    public record Kpi(String key, String label, long value, Long previous, BigDecimal amountInr, String hint, String link) {}

    public record Day(LocalDate day, int touches) {}

    public record Stage(String code, String label, int count, BigDecimal valueInr) {}

    public record Source(String source, int leads, int won) {}

    public record AtRisk(long id, String name, String accountName, String stageLabel, BigDecimal valueInr, String ownerName, int idleDays) {}

    public record Waiting(int replies, int overdueSteps, int gtnDue, int queueToday, int callsThisWeek) {}

    public record Dashboard(String scope, boolean canSeeTeam, String name, LocalDate day, List<Kpi> kpis, Waiting waiting,
                            List<Day> activity, int streak, List<Stage> funnel, List<Source> sources, List<AtRisk> atRisk,
                            InsightWriter.Brief brief, String briefSource, int refreshesLeft, List<PulseService.Item> pulse,
                            List<PulseService.Item> events) {}

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final InsightWriter writer;
    private final PulseService pulse;
    private final ZoneId zone;

    HomeService(JdbcClient jdbc, JsonMapper json, InsightWriter writer, PulseService pulse, @Value("${app.gtn.zone:Asia/Kolkata}") String zone) {
        this.jdbc = jdbc;
        this.json = json;
        this.writer = writer;
        this.pulse = pulse;
        this.zone = ZoneId.of(zone);
    }

    LocalDate today() {
        return LocalDate.now(zone);
    }

    public Dashboard dashboard(CurrentUser user, String requestedScope, boolean refresh) {
        boolean canSeeTeam = user.hasAnyRole(Role.NETWORK_MANAGERS);
        String scope = "TEAM".equalsIgnoreCase(requestedScope) && canSeeTeam ? "TEAM"
            : "MINE".equalsIgnoreCase(requestedScope) || !canSeeTeam ? "MINE" : "TEAM";
        boolean mine = "MINE".equals(scope);
        LocalDate today = today();
        Map<String, Object> p = new HashMap<>();
        p.put("u", user.id());
        p.put("today", today);
        p.put("d7", today.minusDays(6));
        p.put("d14", today.minusDays(13));
        p.put("q", quarterStart(today));

        List<Kpi> kpis = kpis(mine, p);
        Waiting waiting = waiting(mine, p);
        Map<LocalDate, Integer> days = touchesByDay(mine, p, today.minusDays(59));
        List<Day> activity = new ArrayList<>();
        for (int i = 13; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            activity.add(new Day(d, days.getOrDefault(d, 0)));
        }
        int streak = streak(days, today);
        List<Stage> funnel = funnel(mine, p);
        List<Source> sources = sources(mine, p);
        List<AtRisk> atRisk = atRisk(mine, p);
        List<PulseService.Item> news = pulse.latest(6);
        List<PulseService.Item> events = pulse.upcomingEvents(4);

        int used = jdbc.sql("SELECT COUNT(*) FROM home_brief WHERE user_id = :u AND day = :today").params(p).query(Integer.class).single();
        if (refresh && used > REFRESH_PER_DAY) {
            throw new RuleViolationException(List.of("The morning read was refreshed " + REFRESH_PER_DAY + " times today."));
        }
        InsightWriter.Brief brief = refresh ? null : cached(user.id(), today, scope);
        String source = "AI";
        if (brief == null) {
            Map<String, String> pages = pages(atRisk);
            if (writer.enabled()) {
                try {
                    InsightWriter.Result r = writer.write(new InsightWriter.Request(user.name(), scope, today.toString(),
                        facts(kpis, waiting, activity, streak, funnel, sources, atRisk), news.stream().limit(5)
                            .map(n -> n.title() + (n.whyItMatters() == null ? "" : " (" + n.whyItMatters() + ")")).toList(), pages));
                    brief = r.brief();
                    jdbc.sql("INSERT INTO home_brief (user_id, day, scope, content, model) VALUES (:u, :today, :s, :c, :m)")
                        .params(p).param("s", scope).param("c", json.writeValueAsString(brief)).param("m", r.model()).update();
                } catch (RuntimeException e) {
                    LOG.warn("Home AI read failed: {}", e.getMessage());
                }
            }
            if (brief == null) {
                brief = rules(user.name(), waiting, kpis, atRisk, streak);
                source = "RULES";
            }
        }
        int left = Math.max(0, REFRESH_PER_DAY + 1 - jdbc.sql("SELECT COUNT(*) FROM home_brief WHERE user_id = :u AND day = :today")
            .params(p).query(Integer.class).single());
        return new Dashboard(scope, canSeeTeam, user.name(), today, kpis, waiting, activity, streak, funnel, sources, atRisk, brief,
            source, writer.enabled() ? left : 0, news, events);
    }

    private InsightWriter.Brief cached(long userId, LocalDate day, String scope) {
        return jdbc.sql("SELECT content FROM home_brief WHERE user_id = :u AND day = :d AND scope = :s ORDER BY id DESC LIMIT 1")
            .param("u", userId).param("d", day).param("s", scope).query(String.class).optional()
            .map(s -> json.readValue(s, InsightWriter.Brief.class)).orElse(null);
    }

    // ---- The numbers --------------------------------------------------------------------------------------------

    private static String own(boolean mine, String column) {
        return mine ? " AND " + column + " = :u" : "";
    }

    private long count(String sql, Map<String, Object> p) {
        return jdbc.sql(sql).params(p).query(Long.class).single();
    }

    private List<Kpi> kpis(boolean mine, Map<String, Object> p) {
        record Pipe(long n, BigDecimal value, BigDecimal weighted) {}
        Pipe pipe = jdbc.sql("""
                SELECT COUNT(*), COALESCE(SUM(o.value_inr), 0), COALESCE(SUM(o.value_inr * o.probability / 100), 0)
                FROM opportunity o JOIN opportunity_stage s ON s.code = o.stage_code WHERE s.outcome = 'OPEN'""" + own(mine, "o.owner_user_id"))
            .params(p).query((rs, n) -> new Pipe(rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3))).single();
        long leads = count("SELECT COUNT(*) FROM opportunity o WHERE DATE(o.created_at) >= :d7" + own(mine, "o.owner_user_id"), p);
        long leadsBefore = count("SELECT COUNT(*) FROM opportunity o WHERE DATE(o.created_at) >= :d14 AND DATE(o.created_at) < :d7"
            + own(mine, "o.owner_user_id"), p);
        record Won(long n, BigDecimal value) {}
        Won won = jdbc.sql("""
                SELECT COUNT(DISTINCT o.id), COALESCE(SUM(o.value_inr), 0) FROM opportunity o
                JOIN opportunity_stage s ON s.code = o.stage_code
                WHERE s.outcome = 'WON' AND EXISTS (SELECT 1 FROM opportunity_stage_history h WHERE h.opportunity_id = o.id
                    AND h.to_stage = o.stage_code AND DATE(h.changed_at) >= :q)""" + own(mine, "o.owner_user_id"))
            .params(p).query((rs, n) -> new Won(rs.getLong(1), rs.getBigDecimal(2))).single();
        long touches = touches(mine, p, ":d7", ":today");
        long touchesBefore = touches(mine, p, ":d14", "DATE_SUB(:d7, INTERVAL 1 DAY)");
        long replies = replies(mine, p, ":d7", ":today");
        long repliesBefore = replies(mine, p, ":d14", "DATE_SUB(:d7, INTERVAL 1 DAY)");
        long meetings = meetings(mine, p, ":d7", ":today");
        long meetingsBefore = meetings(mine, p, ":d14", "DATE_SUB(:d7, INTERVAL 1 DAY)");
        return List.of(
            new Kpi("PIPELINE", "Open pipeline", pipe.n(), null, pipe.weighted(), "weighted value; " + pipe.n() + " open deals", "/pipeline"),
            new Kpi("LEADS", "New leads, 7 days", leads, leadsBefore, null, null, "/opportunities"),
            new Kpi("TOUCHES", "Touches, 7 days", touches, touchesBefore, null, "messages, calls and meetings logged", "/conversations"),
            new Kpi("REPLIES", "Replies, 7 days", replies, repliesBefore, null, null, "/replies"),
            new Kpi("MEETINGS", "Meetings booked, 7 days", meetings, meetingsBefore, null, null, "/calls"),
            new Kpi("WON", "Won this quarter", won.n(), null, won.value(), null, "/pipeline"));
    }

    private long touches(boolean mine, Map<String, Object> p, String from, String to) {
        return count("SELECT (SELECT COUNT(*) FROM activity x WHERE x.occurred_on BETWEEN " + from + " AND " + to + own(mine, "x.user_id")
            + ") + (SELECT COUNT(*) FROM network_touch t WHERE t.direction = 'OUT' AND t.occurred_on BETWEEN " + from + " AND " + to
            + own(mine, "t.user_id") + ")", p);
    }

    private long replies(boolean mine, Map<String, Object> p, String from, String to) {
        return count("SELECT (SELECT COUNT(*) FROM activity x WHERE x.outcome IN ('REPLIED', 'MEETING_BOOKED') AND x.occurred_on BETWEEN "
            + from + " AND " + to + own(mine, "x.user_id") + ") + (SELECT COUNT(*) FROM network_touch t JOIN network_track k ON k.id = t.track_id"
            + " WHERE t.direction = 'IN' AND t.kind = 'REPLY' AND t.occurred_on BETWEEN " + from + " AND " + to + own(mine, "k.owner_user_id") + ")", p);
    }

    private long meetings(boolean mine, Map<String, Object> p, String from, String to) {
        return count("SELECT (SELECT COUNT(*) FROM activity x WHERE x.outcome = 'MEETING_BOOKED' AND x.occurred_on BETWEEN " + from + " AND "
            + to + own(mine, "x.user_id") + ") + (SELECT COUNT(*) FROM network_stage_change c JOIN network_track k ON k.id = c.track_id"
            + " WHERE c.to_stage = 'CALL_SCHEDULED' AND (c.from_stage IS NULL OR c.from_stage <> 'CALL_SCHEDULED') AND DATE(c.changed_at)"
            + " BETWEEN " + from + " AND " + to + own(mine, "k.owner_user_id") + ")", p);
    }

    private Waiting waiting(boolean mine, Map<String, Object> p) {
        return new Waiting(
            (int) count("SELECT COUNT(*) FROM prospect_reply r WHERE r.status IN ('READY', 'FAILED')" + own(mine, "r.owner_user_id"), p),
            (int) count("SELECT COUNT(*) FROM conversation c WHERE c.status <> 'CLOSED' AND c.next_step_due < :today"
                + own(mine, "c.owner_user_id"), p),
            (int) count("SELECT COUNT(*) FROM network_track t WHERE t.next_action_on <= :today" + own(mine, "t.owner_user_id"), p),
            (int) count("SELECT COUNT(*) FROM prospect_queue_item q WHERE q.status = 'QUEUED' AND q.queued_on = :today"
                + own(mine, "q.user_id"), p),
            (int) count("SELECT (SELECT COUNT(*) FROM conversation c WHERE c.status = 'MEETING_BOOKED' AND c.next_step_due BETWEEN :today"
                + " AND DATE_ADD(:today, INTERVAL 7 DAY)" + own(mine, "c.owner_user_id") + ") + (SELECT COUNT(*) FROM network_track t"
                + " WHERE t.stage = 'CALL_SCHEDULED' AND t.call_on BETWEEN :today AND DATE_ADD(:today, INTERVAL 7 DAY)"
                + own(mine, "t.owner_user_id") + ")", p));
    }

    private Map<LocalDate, Integer> touchesByDay(boolean mine, Map<String, Object> p, LocalDate from) {
        Map<LocalDate, Integer> days = new HashMap<>();
        Map<String, Object> q = new HashMap<>(p);
        q.put("from", from);
        jdbc.sql("""
                SELECT d, SUM(n) FROM (
                    SELECT x.occurred_on AS d, COUNT(*) AS n FROM activity x WHERE x.occurred_on >= :from""" + own(mine, "x.user_id") + """
                     GROUP BY x.occurred_on
                    UNION ALL
                    SELECT t.occurred_on, COUNT(*) FROM network_touch t WHERE t.direction = 'OUT' AND t.occurred_on >= :from""" + own(mine, "t.user_id") + """
                     GROUP BY t.occurred_on) y GROUP BY d
                """).params(q).query((rs, n) -> days.put(rs.getObject(1, LocalDate.class), rs.getInt(2))).list();
        return days;
    }

    /** Working days in a row with at least one touch, up to yesterday (today counts once it has one). */
    static int streak(Map<LocalDate, Integer> days, LocalDate today) {
        int streak = days.getOrDefault(today, 0) > 0 ? 1 : 0;
        for (LocalDate d = today.minusDays(1); d.isAfter(today.minusDays(60)); d = d.minusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) {
                continue;
            }
            if (days.getOrDefault(d, 0) == 0) {
                break;
            }
            streak++;
        }
        return streak;
    }

    private List<Stage> funnel(boolean mine, Map<String, Object> p) {
        return jdbc.sql("""
                SELECT s.code, s.label, COUNT(o.id), COALESCE(SUM(o.value_inr), 0) FROM opportunity_stage s
                LEFT JOIN opportunity o ON o.stage_code = s.code""" + (mine ? " AND o.owner_user_id = :u" : "") + """
                 WHERE s.outcome = 'OPEN' GROUP BY s.code, s.label, s.sort_order ORDER BY s.sort_order
                """).params(p).query((rs, n) -> new Stage(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getBigDecimal(4))).list();
    }

    private List<Source> sources(boolean mine, Map<String, Object> p) {
        return jdbc.sql("""
                SELECT COALESCE(o.lead_source, 'UNKNOWN'), COUNT(*), SUM(s.outcome = 'WON') FROM opportunity o
                JOIN opportunity_stage s ON s.code = o.stage_code WHERE o.created_at > NOW() - INTERVAL 90 DAY""" + own(mine, "o.owner_user_id") + """
                 GROUP BY COALESCE(o.lead_source, 'UNKNOWN') ORDER BY COUNT(*) DESC
                """).params(p).query((rs, n) -> new Source(rs.getString(1), rs.getInt(2), rs.getInt(3))).list();
    }

    private List<AtRisk> atRisk(boolean mine, Map<String, Object> p) {
        return jdbc.sql("""
                SELECT * FROM (
                    SELECT o.id, o.name, a.name AS account, s.label, o.value_inr, u.full_name,
                        DATEDIFF(:today, GREATEST(DATE(o.updated_at), COALESCE((SELECT MAX(c.last_touch_on) FROM conversation c
                            WHERE c.opportunity_id = o.id), DATE(o.updated_at)))) AS idle
                    FROM opportunity o JOIN opportunity_stage s ON s.code = o.stage_code JOIN account a ON a.id = o.account_id
                    JOIN app_user u ON u.id = o.owner_user_id
                    WHERE s.outcome = 'OPEN'""" + own(mine, "o.owner_user_id") + """
                ) x WHERE idle >= %d ORDER BY value_inr IS NULL, value_inr DESC, idle DESC LIMIT 5
                """.formatted(AT_RISK_DAYS)).params(p)
            .query((rs, n) -> new AtRisk(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5),
                rs.getString(6), rs.getInt(7))).list();
    }

    // ---- The read -----------------------------------------------------------------------------------------------

    private static Map<String, String> pages(List<AtRisk> atRisk) {
        Map<String, String> pages = new LinkedHashMap<>();
        pages.put("/replies", "replies waiting to be confirmed and answered");
        pages.put("/calls", "upcoming calls with their prep");
        pages.put("/conversations", "conversations and their overdue next steps");
        pages.put("/prospecting", "today's queue of people to approach");
        pages.put("/network", "GTN: the warm network and who is due today");
        pages.put("/leads/new", "add a new lead");
        pages.put("/pipeline", "the pipeline by stage");
        pages.put("/pulse", "GCC news and events");
        pages.put("/accounts", "accounts and their research");
        atRisk.forEach(a -> pages.put("/opportunities/" + a.id(), "the deal " + a.name() + " at " + a.accountName()));
        return pages;
    }

    private static List<String> facts(List<Kpi> kpis, Waiting w, List<Day> activity, int streak, List<Stage> funnel, List<Source> sources,
                                      List<AtRisk> atRisk) {
        List<String> f = new ArrayList<>();
        for (Kpi k : kpis) {
            f.add(k.label() + ": " + k.value() + (k.previous() == null ? "" : " (the 7 days before: " + k.previous() + ")")
                + (k.amountInr() == null ? "" : ", INR " + k.amountInr().toBigInteger()));
        }
        f.add("Waiting today: " + w.replies() + " replies to confirm, " + w.overdueSteps() + " overdue next steps, " + w.gtnDue()
            + " GTN contacts due, " + w.queueToday() + " people in today's prospecting queue, " + w.callsThisWeek() + " calls in the next 7 days");
        f.add("Touches per day, last 14 days, oldest first: " + activity.stream().map(d -> String.valueOf(d.touches())).toList());
        f.add("Streak: " + streak + " working days in a row with at least one touch");
        f.add("Open deals by stage: " + funnel.stream().map(s -> s.label() + " " + s.count()).toList());
        f.add("Leads by source, last 90 days (leads/won): " + sources.stream().map(s -> s.source() + " " + s.leads() + "/" + s.won()).toList());
        atRisk.forEach(a -> f.add("At risk: " + a.name() + " at " + a.accountName() + " (" + a.stageLabel() + "), no touch for " + a.idleDays()
            + " days, owner " + a.ownerName()));
        return f;
    }

    /** Without the agent: the same moves, in order of value. */
    static InsightWriter.Brief rules(String name, Waiting w, List<Kpi> kpis, List<AtRisk> atRisk, int streak) {
        List<InsightWriter.Move> moves = new ArrayList<>();
        if (w.replies() > 0) moves.add(new InsightWriter.Move("Answer the " + w.replies() + " repl" + (w.replies() == 1 ? "y" : "ies") + " waiting", "/replies"));
        if (w.callsThisWeek() > 0) moves.add(new InsightWriter.Move("Read the prep for your " + w.callsThisWeek() + " upcoming call" + (w.callsThisWeek() == 1 ? "" : "s"), "/calls"));
        if (!atRisk.isEmpty()) moves.add(new InsightWriter.Move("Wake up " + atRisk.get(0).name() + ": no touch for " + atRisk.get(0).idleDays() + " days",
            "/opportunities/" + atRisk.get(0).id()));
        if (w.overdueSteps() > 0) moves.add(new InsightWriter.Move("Clear " + w.overdueSteps() + " overdue next step" + (w.overdueSteps() == 1 ? "" : "s"), "/conversations"));
        if (w.queueToday() > 0) moves.add(new InsightWriter.Move("Send notes to the " + w.queueToday() + " people in today's queue", "/prospecting"));
        if (w.gtnDue() > 0) moves.add(new InsightWriter.Move("Nudge " + w.gtnDue() + " people in your network", "/network"));
        if (moves.isEmpty()) moves.add(new InsightWriter.Move("Find new people to approach at your best accounts", "/prospecting"));
        Kpi touches = kpis.stream().filter(k -> "TOUCHES".equals(k.key())).findFirst().orElse(null);
        List<InsightWriter.Insight> insights = new ArrayList<>();
        if (touches != null && touches.previous() != null) {
            insights.add(new InsightWriter.Insight(touches.value() >= touches.previous() ? "WIN" : "TREND",
                touches.value() + " touches in the last 7 days, against " + touches.previous() + " the week before."));
        }
        if (!atRisk.isEmpty()) insights.add(new InsightWriter.Insight("RISK", atRisk.size() + " open deal" + (atRisk.size() == 1 ? " has" : "s have")
            + " had no touch for " + AT_RISK_DAYS + " days or more."));
        if (streak > 1) insights.add(new InsightWriter.Insight("WIN", streak + " working days in a row with outreach. Keep it going."));
        int n = Math.min(3, moves.size());
        String headline = n == 1 ? "One move will push business forward today." : (n == 2 ? "Two" : "Three") + " moves will push business forward today.";
        return new InsightWriter.Brief(headline, insights, moves.subList(0, n));
    }

    private static LocalDate quarterStart(LocalDate d) {
        return d.withDayOfMonth(1).withMonth(((d.getMonthValue() - 1) / 3) * 3 + 1);
    }

}
