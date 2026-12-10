package com.codewalnut.bd.home;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.codewalnut.bd.TestData;
import com.codewalnut.bd.admin.UserDirectory;
import com.codewalnut.bd.assist.InsightWriter;
import com.codewalnut.bd.shared.Role;

/** Home (ADR-0029). The AI read is a stub; companies and people are fictional. */
@SpringBootTest
@ActiveProfiles("test")
class HomeIntegrationTest {

    static final AtomicReference<InsightWriter.Request> SEEN = new AtomicReference<>();
    static final AtomicInteger CALLS = new AtomicInteger();

    @TestConfiguration
    static class Stub {
        @Bean
        @Primary
        InsightWriter stubInsightWriter() {
            return new InsightWriter() {
                public boolean enabled() {
                    return true;
                }

                public Result write(Request r) {
                    CALLS.incrementAndGet();
                    SEEN.set(r);
                    return new Result(new Brief("A strong week: replies are up.", List.of(new Insight("WIN", "3 replies this week.")),
                        List.of(new Move("Answer the reply waiting", "/replies"))), "stub");
                }
            };
        }
    }

    static final String ADMIN = "admin@example-gcc.test";
    static final String SALES = "sales.person@example-gcc.test";

    @Autowired WebApplicationContext context;
    @Autowired JdbcClient jdbc;
    @Autowired UserDirectory users;

    MockMvc mvc;
    long admin;
    long sales;
    LocalDate today;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        TestData.clear(jdbc);
        CALLS.set(0);
        today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        admin = users.recordSignIn(ADMIN, "Admin Person").id();
        sales = users.recordSignIn(SALES, "Sales Person").id();
        users.setRoles(sales, EnumSet.of(Role.ACCOUNT_EXECUTIVE), admin);
        jdbc.sql("INSERT INTO parent_company (name) VALUES ('Alpha Corp')").update();
        jdbc.sql("""
                INSERT INTO account (parent_company_id, name, city, website_domain, relationship, owner_user_id, source)
                SELECT id, 'Alpha Bengaluru', 'Bengaluru', 'alpha-gcc.test', 'PROSPECT', :o, 'test' FROM parent_company
                """).param("o", admin).update();
        long account = jdbc.sql("SELECT id FROM account").query(Long.class).single();
        // Two open deals: the sales person's new lead, and the admin's deal untouched for 20 days.
        jdbc.sql("""
                INSERT INTO opportunity (account_id, name, opportunity_type, owner_user_id, stage_code, value_inr, probability, lead_source)
                VALUES (:a, 'New React team', 'STAFF_AUGMENTATION', :s, 'LEAD', 1000000, 5, 'INBOUND'),
                       (:a, 'Quiet data deal', 'STAFF_AUGMENTATION', :o, 'PROPOSAL', 5000000, 50, 'REFERRAL')
                """).param("a", account).param("s", sales).param("o", admin).update();
        jdbc.sql("UPDATE opportunity SET updated_at = NOW() - INTERVAL 20 DAY, created_at = NOW() - INTERVAL 30 DAY WHERE name = 'Quiet data deal'")
            .update();
        // Touches: the sales person today and on each of the last few days; one reply.
        for (int i = 0; i < 3; i++) {
            jdbc.sql("""
                    INSERT INTO activity (account_id, user_id, channel, occurred_on, summary, outcome)
                    VALUES (:a, :u, 'EMAIL', :d, 'Followed up', :o)
                    """).param("a", account).param("u", sales).param("d", today.minusDays(i)).param("o", i == 0 ? "REPLIED" : "NO_REPLY").update();
        }
        jdbc.sql("""
                INSERT INTO pulse_item (kind, title, city, title_hash, origin, why_it_matters)
                VALUES ('NEW_CENTRE', 'Alpha Corp opens a second centre', 'Bengaluru', 'h1', 'SWEEP', 'Offer a pod')
                """).update();
    }

    @Test
    void theTeamViewHasRealNumbersAndAnAiReadWrittenOnceADay() throws Exception {
        mvc.perform(get("/api/v1/home").with(user(ADMIN)))
            .andExpect(jsonPath("$.scope").value("TEAM")).andExpect(jsonPath("$.canSeeTeam").value(true))
            .andExpect(jsonPath("$.kpis[?(@.key == 'PIPELINE')].value").value(org.hamcrest.Matchers.contains(2)))
            .andExpect(jsonPath("$.kpis[?(@.key == 'PIPELINE')].amountInr").value(org.hamcrest.Matchers.contains(2550000.0)))
            .andExpect(jsonPath("$.kpis[?(@.key == 'LEADS')].value").value(org.hamcrest.Matchers.contains(1)))
            .andExpect(jsonPath("$.kpis[?(@.key == 'TOUCHES')].value").value(org.hamcrest.Matchers.contains(3)))
            .andExpect(jsonPath("$.kpis[?(@.key == 'REPLIES')].value").value(org.hamcrest.Matchers.contains(1)))
            .andExpect(jsonPath("$.atRisk[0].name").value("Quiet data deal"))
            .andExpect(jsonPath("$.atRisk[0].idleDays").value(20))
            .andExpect(jsonPath("$.activity.length()").value(14))
            .andExpect(jsonPath("$.activity[13].touches").value(1))
            .andExpect(jsonPath("$.sources[?(@.source == 'INBOUND')].leads").value(org.hamcrest.Matchers.contains(1)))
            .andExpect(jsonPath("$.pulse[0].title").value("Alpha Corp opens a second centre"))
            .andExpect(jsonPath("$.brief.headline").value("A strong week: replies are up."))
            .andExpect(jsonPath("$.briefSource").value("AI"));
        // The read saw the numbers and the news, and only BeeDi pages as links (the risky deal included).
        assertThat(SEEN.get().facts()).anyMatch(f -> f.startsWith("Touches, 7 days: 3"));
        assertThat(SEEN.get().facts()).anyMatch(f -> f.contains("Quiet data deal") && f.contains("no touch for 20 days"));
        assertThat(SEEN.get().pulse()).containsExactly("Alpha Corp opens a second centre (Offer a pod)");
        Map<String, String> pages = SEEN.get().pages();
        assertThat(pages).containsKeys("/replies", "/pulse").anySatisfy((k, v) -> assertThat(k).startsWith("/opportunities/"));

        // Kept for the day: a second visit doesn't call the agent again; Refresh does.
        mvc.perform(get("/api/v1/home").with(user(ADMIN))).andExpect(jsonPath("$.brief.headline").value("A strong week: replies are up."));
        assertThat(CALLS.get()).isEqualTo(1);
        mvc.perform(post("/api/v1/home/refresh").with(user(ADMIN)).with(csrf())).andExpect(jsonPath("$.refreshesLeft").value(4));
        assertThat(CALLS.get()).isEqualTo(2);
    }

    @Test
    void othersSeeTheirOwnNumbers() throws Exception {
        mvc.perform(get("/api/v1/home").param("scope", "TEAM").with(user(SALES)))
            .andExpect(jsonPath("$.scope").value("MINE")).andExpect(jsonPath("$.canSeeTeam").value(false))
            .andExpect(jsonPath("$.kpis[?(@.key == 'PIPELINE')].value").value(org.hamcrest.Matchers.contains(1)))
            .andExpect(jsonPath("$.atRisk.length()").value(0))
            .andExpect(jsonPath("$.streak").value(3));
        mvc.perform(get("/api/v1/home").param("scope", "MINE").with(user(ADMIN)))
            .andExpect(jsonPath("$.kpis[?(@.key == 'TOUCHES')].value").value(org.hamcrest.Matchers.contains(0)));
    }

    @Test
    void withoutTheAgentTheMovesComeFromRules() {
        var w = new HomeService.Waiting(2, 1, 0, 5, 1);
        var brief = HomeService.rules("Admin Person", w, List.of(new HomeService.Kpi("TOUCHES", "Touches", 12, 8L, null, null, "/")),
            List.of(new HomeService.AtRisk(7, "Quiet data deal", "Alpha Bengaluru", "Proposal", null, "Admin Person", 20)), 4);
        assertThat(brief.headline()).isEqualTo("Three moves will push business forward today.");
        assertThat(brief.moves()).extracting(InsightWriter.Move::link).containsExactly("/replies", "/calls", "/opportunities/7");
        assertThat(brief.insights()).extracting(InsightWriter.Insight::kind).containsExactly("WIN", "RISK", "WIN");
    }
}
