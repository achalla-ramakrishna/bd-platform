package com.codewalnut.bd.pulse;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.codewalnut.bd.TestData;
import com.codewalnut.bd.admin.UserDirectory;
import com.codewalnut.bd.assist.PulseFinder;
import com.codewalnut.bd.shared.Role;

/** GCC Pulse (ADR-0028). The agent is a stub; companies are fictional. */
@SpringBootTest
@ActiveProfiles("test")
class PulseIntegrationTest {

    static final AtomicReference<String> PASTED = new AtomicReference<>();

    @TestConfiguration
    static class Stub {
        @Bean
        @Primary
        PulseFinder stubPulseFinder() {
            return new PulseFinder() {
                public boolean enabled() {
                    return true;
                }

                public Result sweep(List<String> cities, LocalDate today, List<String> known) {
                    return new Result(List.of(
                        new Item("NEW_CENTRE", "Alpha Corp opens a second centre in Bengaluru", "A new campus for 2,000 engineers.",
                            "Alpha Corp", "Bengaluru", today.toString(), "", "https://news.example.test/alpha", "Example News",
                            "Offer a pod for the new campus"),
                        new Item("EXPANSION", "alpha corp OPENS a second centre in Bengaluru!", "Same story elsewhere.", "Alpha Corp",
                            "Bengaluru", "", "", "https://other.example.test/alpha", "Other News", ""),
                        new Item("EVENT", "GCC Leaders Summit", "An annual summit.", "GCC Leaders Summit", "Hyderabad", "",
                            today.plusDays(20).toString(), "https://events.example.test/summit", "Events", "Book a stall")), "stub");
                }

                public Item read(String text, String url, LocalDate today) {
                    PASTED.set(text);
                    return new Item("LEADERSHIP", "Beta Labs names a new centre head", "From a post.", "Beta Labs", "Pune",
                        today.toString(), "", url, "LinkedIn post shared by a team member", "Congratulate and connect");
                }
            };
        }
    }

    static final String ADMIN = "admin@example-gcc.test";
    static final String SALES = "sales.person@example-gcc.test";
    static final String DELIVERY = "delivery.person@example-gcc.test";

    @Autowired WebApplicationContext context;
    @Autowired JdbcClient jdbc;
    @Autowired UserDirectory users;

    MockMvc mvc;
    long account;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        TestData.clear(jdbc);
        long admin = users.recordSignIn(ADMIN, "Admin Person").id();
        users.setRoles(users.recordSignIn(SALES, "Sales Person").id(), EnumSet.of(Role.ACCOUNT_EXECUTIVE), admin);
        users.setRoles(users.recordSignIn(DELIVERY, "Delivery Person").id(), EnumSet.of(Role.DELIVERY), admin);
        jdbc.sql("INSERT INTO parent_company (name) VALUES ('Alpha Corp')").update();
        jdbc.sql("""
                INSERT INTO account (parent_company_id, name, city, website_domain, relationship, owner_user_id, source)
                SELECT id, 'Alpha Bengaluru', 'Bengaluru', 'alpha-gcc.test', 'PROSPECT', :o, 'test' FROM parent_company
                """).param("o", admin).update();
        account = jdbc.sql("SELECT id FROM account").query(Long.class).single();
    }

    @Test
    void theSweepAddsSourcedNewsOnceAndLinksItToOurAccounts() throws Exception {
        mvc.perform(post("/api/v1/pulse/refresh").with(user(DELIVERY)).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/pulse/refresh").with(user(SALES)).with(csrf()))
            .andExpect(jsonPath("$.found").value(3)).andExpect(jsonPath("$.added").value(2));
        // Everyone reads the feed; the duplicate (same headline) was skipped; the company is linked to our account.
        mvc.perform(get("/api/v1/pulse").with(user(DELIVERY)))
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.items[?(@.kind == 'NEW_CENTRE')].accountId").value(Matchers.contains((int) account)))
            .andExpect(jsonPath("$.items[?(@.kind == 'NEW_CENTRE')].whyItMatters").value(Matchers.contains("Offer a pod for the new campus")))
            .andExpect(jsonPath("$.refreshesLeftToday").value(2));
        mvc.perform(get("/api/v1/pulse").param("kind", "EVENT").with(user(ADMIN))).andExpect(jsonPath("$.items[0].city").value("Hyderabad"));
        mvc.perform(get("/api/v1/pulse").param("city", "Pune").with(user(ADMIN))).andExpect(jsonPath("$.items.length()").value(0));

        // A second sweep adds nothing new; after three refreshes a day, it waits for tomorrow.
        mvc.perform(post("/api/v1/pulse/refresh").with(user(SALES)).with(csrf())).andExpect(jsonPath("$.added").value(0));
        mvc.perform(post("/api/v1/pulse/refresh").with(user(SALES)).with(csrf())).andExpect(status().isOk());
        mvc.perform(post("/api/v1/pulse/refresh").with(user(SALES)).with(csrf())).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void peopleShareWhatTheySeeAndLeadsHideWhatIsWrong() throws Exception {
        String r = mvc.perform(post("/api/v1/pulse/share").with(user(SALES)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\": \"Delighted to share that I am joining Beta Labs as centre head in Pune.\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.origin").value("SHARED"))
            .andExpect(jsonPath("$.sharedBy").value("Sales Person")).andExpect(jsonPath("$.kind").value("LEADERSHIP"))
            .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(PASTED.get()).startsWith("Delighted to share");
        mvc.perform(post("/api/v1/pulse/share").with(user(SALES)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"text\": \"Delighted to share that I am joining Beta Labs as centre head in Pune.\"}")).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/pulse/share").with(user(SALES)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"text\": \"x\", \"url\": \"not a link\"}")).andExpect(status().isUnprocessableEntity());

        long id = ((Number) com.jayway.jsonpath.JsonPath.read(r, "$.id")).longValue();
        mvc.perform(delete("/api/v1/pulse/" + id).with(user(SALES)).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/pulse/" + id).with(user(ADMIN)).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/pulse").with(user(ADMIN))).andExpect(jsonPath("$.items.length()").value(0));
    }
}
