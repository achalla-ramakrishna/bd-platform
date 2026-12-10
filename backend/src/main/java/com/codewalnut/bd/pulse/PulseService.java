package com.codewalnut.bd.pulse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;

import com.codewalnut.bd.accounts.AccountRegistry;
import com.codewalnut.bd.assist.PulseFinder;
import com.codewalnut.bd.assist.ResearchException;
import com.codewalnut.bd.shared.AuditLog;
import com.codewalnut.bd.shared.ConflictException;
import com.codewalnut.bd.shared.CurrentUser;
import com.codewalnut.bd.shared.NotFoundException;
import com.codewalnut.bd.shared.Role;
import com.codewalnut.bd.shared.RuleViolationException;

/**
 * GCC Pulse (ADR-0028): the daily sweep of public GCC news and events, posts people share, de-duplicated by link and
 * title, and linked to our accounts by company name.
 */
@Service
public class PulseService {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(PulseService.class);
    static final int REFRESH_PER_DAY = 3;

    public record Item(long id, String kind, String title, String summary, String company, String city, LocalDate happenedOn,
                       LocalDate eventOn, String url, String sourceName, String whyItMatters, Long accountId, String accountName,
                       String origin, String sharedBy, Instant createdAt) {}

    public record Feed(List<Item> items, List<String> cities, boolean enabled, int refreshesLeftToday, Instant lastSweepAt,
                       String lastSweepError) {}

    public record SweepResult(int found, int added, String error) {}

    /** A shared post: the pasted text (and link), or the fields filled by hand when the agent is off. */
    public record Share(String text, String url, String kind, String title, String summary, String company, String city,
                        LocalDate eventOn) {}

    private final JdbcClient jdbc;
    private final PulseFinder finder;
    private final AccountRegistry accounts;
    private final AuditLog audit;
    private final List<String> cities;
    private final ZoneId zone;

    PulseService(JdbcClient jdbc, PulseFinder finder, AccountRegistry accounts, AuditLog audit,
                 @Value("${app.pulse.cities:Bengaluru,Hyderabad,Pune,Chennai,Delhi NCR,Mumbai}") List<String> cities,
                 @Value("${app.gtn.zone:Asia/Kolkata}") String zone) {
        this.jdbc = jdbc;
        this.finder = finder;
        this.accounts = accounts;
        this.audit = audit;
        this.cities = cities.stream().map(String::strip).filter(c -> !c.isEmpty()).toList();
        this.zone = ZoneId.of(zone);
    }

    LocalDate today() {
        return LocalDate.now(zone);
    }

    // ---- The sweep --------------------------------------------------------------------------------------------

    /** The daily sweep (scheduled), or "Refresh now" (pipeline roles, a few times a day). */
    public SweepResult sweep(CurrentUser user) {
        if (!finder.enabled()) {
            throw new RuleViolationException(List.of("The news sweep needs ANTHROPIC_API_KEY. You can still share posts by hand."));
        }
        if (user != null) {
            user.require(Role.PIPELINE_EDITORS);
            if (refreshesLeftToday() <= 0) {
                throw new RuleViolationException(List.of("Pulse was refreshed " + REFRESH_PER_DAY + " times today. It refreshes "
                    + "again tomorrow morning."));
            }
        }
        var key = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO pulse_sweep (started_by) VALUES (:u)").param("u", user == null ? null : user.id()).update(key);
        long sweepId = key.getKey().longValue();
        List<String> known = jdbc.sql("SELECT title FROM pulse_item WHERE created_at > NOW() - INTERVAL 14 DAY ORDER BY id DESC LIMIT 60")
            .query(String.class).list();
        try {
            PulseFinder.Result r = finder.sweep(cities, today(), known);
            int added = 0;
            for (PulseFinder.Item i : r.items()) {
                if (store(i, "SWEEP", null) != null) {
                    added++;
                }
            }
            jdbc.sql("UPDATE pulse_sweep SET found = :f, added = :a WHERE id = :id").param("f", r.items().size()).param("a", added)
                .param("id", sweepId).update();
            return new SweepResult(r.items().size(), added, null);
        } catch (ResearchException e) {
            jdbc.sql("UPDATE pulse_sweep SET error = :e WHERE id = :id").param("e", cut(e.getMessage(), 500)).param("id", sweepId).update();
            return new SweepResult(0, 0, e.getMessage());
        } catch (RuntimeException e) {
            LOG.error("GCC Pulse sweep failed", e);
            jdbc.sql("UPDATE pulse_sweep SET error = 'The sweep failed. Try again later.' WHERE id = :id").param("id", sweepId).update();
            return new SweepResult(0, 0, "The sweep failed. Try again later.");
        }
    }

    int refreshesLeftToday() {
        int used = jdbc.sql("SELECT COUNT(*) FROM pulse_sweep WHERE started_by IS NOT NULL AND started_at >= CURRENT_DATE")
            .query(Integer.class).single();
        return Math.max(0, REFRESH_PER_DAY - used);
    }

    /** Stores an item unless its link or title is already there; returns its id, or null for a duplicate. */
    private Long store(PulseFinder.Item i, String origin, Long sharedBy) {
        String title = cut(clean(i.title()), 300);
        if (title == null) {
            return null;
        }
        String url = clean(i.url());
        String urlHash = url == null ? null : sha(url.toLowerCase(Locale.ROOT).replaceAll("[#?].*$", "").replaceAll("/+$", ""));
        String titleHash = sha(title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip());
        int dupes = jdbc.sql("SELECT COUNT(*) FROM pulse_item WHERE title_hash = :t OR (:u IS NOT NULL AND url_hash = :u)")
            .param("t", titleHash).param("u", urlHash).query(Integer.class).single();
        if (dupes > 0) {
            return null;
        }
        String company = cut(clean(i.company()), 200);
        String city = cut(clean(i.city()), 80);
        Map<String, Object> p = new HashMap<>();
        p.put("kind", PulseFinder.KINDS.contains(i.kind()) ? i.kind() : "OTHER");
        p.put("title", title);
        p.put("summary", cut(clean(i.summary()), 1000));
        p.put("company", company);
        p.put("city", city);
        p.put("happened", date(i.happenedOn()));
        p.put("event", date(i.eventOn()));
        p.put("url", cut(url, 1000));
        p.put("uh", urlHash);
        p.put("th", titleHash);
        p.put("source", cut(clean(i.sourceName()), 200));
        p.put("why", cut(clean(i.whyItMatters()), 500));
        p.put("account", account(company, city));
        p.put("origin", origin);
        p.put("by", sharedBy);
        var key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO pulse_item (kind, title, summary, company, city, happened_on, event_on, url, url_hash, title_hash,
                    source_name, why_it_matters, account_id, origin, shared_by)
                VALUES (:kind, :title, :summary, :company, :city, :happened, :event, :url, :uh, :th, :source, :why, :account,
                    :origin, :by)
                """).params(p).update(key);
        return key.getKey().longValue();
    }

    /** Our account for this company: in the same city if there is one. */
    private Long account(String company, String city) {
        if (company == null || company.length() < 3) {
            return null;
        }
        List<AccountRegistry.Found> found = accounts.search(company, 5);
        return found.stream().filter(f -> city != null && city.equalsIgnoreCase(f.city())).findFirst()
            .or(() -> found.stream().findFirst()).map(AccountRegistry.Found::id).orElse(null);
    }

    // ---- Sharing ----------------------------------------------------------------------------------------------

    /** A person shares a post or article (a LinkedIn post copied by hand included): the agent reads only the text. */
    public Item share(Share in, CurrentUser user) {
        user.require(Role.PIPELINE_EDITORS);
        String text = in == null ? null : clean(in.text());
        String url = in == null ? null : clean(in.url());
        if (url != null && !url.matches("(?i)^https?://\\S+$")) {
            throw new RuleViolationException(List.of("The link should start with https://"));
        }
        PulseFinder.Item item;
        if (text != null && finder.enabled()) {
            if (text.length() > 6000) {
                throw new RuleViolationException(List.of("Paste at most 6,000 characters: the post itself is enough."));
            }
            item = finder.read(text, url, today());
            item = new PulseFinder.Item(item.kind(), item.title(), item.summary(), item.company(), item.city(), item.happenedOn(),
                item.eventOn(), url != null ? url : item.url(), item.sourceName(), item.whyItMatters());
        } else {
            if (in == null || clean(in.title()) == null) {
                throw new RuleViolationException(List.of(finder.enabled() ? "Paste the post, or give it a title."
                    : "Give the news a title (the agent is off, so fill in the fields)."));
            }
            String kind = in.kind() == null ? "OTHER" : in.kind().strip().toUpperCase(Locale.ROOT);
            item = new PulseFinder.Item(kind, in.title(), in.summary() != null ? in.summary() : text, in.company(), in.city(),
                today().toString(), in.eventOn() == null ? null : in.eventOn().toString(), url, null, null);
        }
        Long id = store(item, "SHARED", user.id());
        if (id == null) {
            throw new ConflictException("This news is already in Pulse.");
        }
        audit.record("pulse_item", id, AuditLog.Action.CREATE, Map.of("origin", "SHARED"), user.id());
        return get(id);
    }

    /** Hide an item that is wrong or not relevant (BD leads, Leadership, Admins). */
    public void hide(long id, CurrentUser user) {
        user.require(Role.NETWORK_MANAGERS);
        if (jdbc.sql("UPDATE pulse_item SET hidden = TRUE WHERE id = :id").param("id", id).update() == 0) {
            throw new NotFoundException("Pulse item", id);
        }
        audit.record("pulse_item", id, AuditLog.Action.UPDATE, Map.of("hidden", true), user.id());
    }

    // ---- Reading ----------------------------------------------------------------------------------------------

    /** The feed: newest first, optionally one kind or one city, from the last {@code days} days; upcoming events stay. */
    public Feed feed(String kind, String city, int days) {
        StringBuilder where = new StringBuilder("NOT p.hidden AND (p.created_at > NOW() - INTERVAL :days DAY OR p.event_on >= CURRENT_DATE)");
        Map<String, Object> params = new HashMap<>();
        params.put("days", Math.max(1, Math.min(days, 90)));
        if (kind != null && !kind.isBlank()) {
            where.append(" AND p.kind = :kind");
            params.put("kind", kind.strip().toUpperCase(Locale.ROOT));
        }
        if (city != null && !city.isBlank()) {
            where.append(" AND p.city = :city");
            params.put("city", city.strip());
        }
        record Last(Instant at, String error) {}
        Last last = jdbc.sql("SELECT started_at, error FROM pulse_sweep ORDER BY id DESC LIMIT 1")
            .query((rs, n) -> new Last(rs.getTimestamp(1).toInstant(), rs.getString(2))).optional().orElse(new Last(null, null));
        return new Feed(list(where.toString(), params, 200), cities, finder.enabled(), refreshesLeftToday(), last.at(), last.error());
    }

    /** The newest news (events are listed apart), for the Home dashboard. */
    public List<Item> latest(int n) {
        return list("NOT p.hidden AND p.kind <> 'EVENT'", Map.of(), n);
    }

    /** Upcoming events, soonest first. */
    public List<Item> upcomingEvents(int n) {
        return jdbc.sql(SELECT + " WHERE NOT p.hidden AND p.kind = 'EVENT' AND p.event_on >= CURRENT_DATE ORDER BY p.event_on LIMIT " + n)
            .query((rs, i) -> map(rs)).list();
    }

    public Item get(long id) {
        return list("p.id = :id", Map.of("id", id), 1).stream().findFirst().orElseThrow(() -> new NotFoundException("Pulse item", id));
    }

    private static final String SELECT = """
        SELECT p.id, p.kind, p.title, p.summary, p.company, p.city, p.happened_on, p.event_on, p.url, p.source_name,
            p.why_it_matters, p.account_id, a.name, p.origin, u.full_name, p.created_at
        FROM pulse_item p LEFT JOIN account a ON a.id = p.account_id LEFT JOIN app_user u ON u.id = p.shared_by""";

    private List<Item> list(String where, Map<String, Object> params, int limit) {
        return jdbc.sql(SELECT + " WHERE " + where + " ORDER BY p.created_at DESC, p.id DESC LIMIT " + limit).params(params)
            .query((rs, n) -> map(rs)).list();
    }

    private static Item map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Item(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
            rs.getObject(7, LocalDate.class), rs.getObject(8, LocalDate.class), rs.getString(9), rs.getString(10), rs.getString(11),
            rs.getObject(12, Long.class), rs.getString(13), rs.getString(14), rs.getString(15), rs.getTimestamp(16).toInstant());
    }

    // ---- Helpers ----------------------------------------------------------------------------------------------

    private static LocalDate date(String s) {
        try {
            return s == null || s.isBlank() ? null : LocalDate.parse(s.strip());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static String cut(String s, int max) {
        return s == null ? null : s.length() > max ? s.substring(0, max) : s;
    }

    static String sha(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
