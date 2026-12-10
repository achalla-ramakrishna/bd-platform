package com.codewalnut.bd.leads;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.EnumSet;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.codewalnut.bd.TestData;
import com.codewalnut.bd.admin.UserDirectory;
import com.codewalnut.bd.shared.Role;
import com.jayway.jsonpath.JsonPath;

/** New lead (ADR-0027). Companies and people are fictional. */
@SpringBootTest
@ActiveProfiles("test")
class NewLeadIntegrationTest {

    static final String ADMIN = "admin@example-gcc.test";
    static final String DELIVERY = "delivery.person@example-gcc.test";

    @Autowired WebApplicationContext context;
    @Autowired JdbcClient jdbc;
    @Autowired UserDirectory users;

    MockMvc mvc;
    long account;
    long contact;
    long opportunity;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        TestData.clear(jdbc);
        long admin = users.recordSignIn(ADMIN, "Admin Person").id();
        users.setRoles(users.recordSignIn(DELIVERY, "Delivery Person").id(), EnumSet.of(Role.DELIVERY), admin);
        jdbc.sql("INSERT INTO parent_company (name) VALUES ('Alpha Corp')").update();
        jdbc.sql("""
                INSERT INTO account (parent_company_id, name, city, website_domain, relationship, owner_user_id, source)
                SELECT id, 'Alpha Bengaluru', 'Bengaluru', 'alpha-gcc.test', 'PROSPECT', :o, 'test' FROM parent_company
                """).param("o", admin).update();
        account = jdbc.sql("SELECT id FROM account").query(Long.class).single();
        jdbc.sql("""
                INSERT INTO contact (account_id, full_name, title, persona, source, consent_basis)
                VALUES (:a, 'Person One', 'Head of Engineering', 'CENTRE_HEAD', 'test', 'BUSINESS_CONTACT')
                """).param("a", account).update();
        contact = jdbc.sql("SELECT id FROM contact").query(Long.class).single();
        String o = json(post("/api/v1/opportunities"), """
                {"accountId": %d, "name": "Java team for the platform", "type": "STAFF_AUGMENTATION", "ownerId": %d}
                """.formatted(account, admin)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        opportunity = ((Number) JsonPath.read(o, "$.id")).longValue();
    }

    ResultActions json(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String body) throws Exception {
        return mvc.perform(req.with(user(ADMIN)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void matchesWhatWeAlreadyHave() throws Exception {
        mvc.perform(get("/api/v1/leads/match").param("company", "Alpha").param("person", "One").with(user(ADMIN)))
            .andExpect(jsonPath("$.accounts[0].name").value("Alpha Bengaluru"))
            .andExpect(jsonPath("$.accounts[0].openOpportunities[0].name").value("Java team for the platform"))
            .andExpect(jsonPath("$.accounts[0].contacts[0].fullName").value("Person One"));
        mvc.perform(get("/api/v1/leads/match").param("domain", "https://www.alpha-gcc.test/").with(user(ADMIN)))
            .andExpect(jsonPath("$.accounts.length()").value(1));
        mvc.perform(get("/api/v1/leads/match").param("company", "Nobody Ltd").with(user(ADMIN)))
            .andExpect(jsonPath("$.accounts.length()").value(0));
    }

    @Test
    void aNewCompanyBecomesAnAccountContactOpportunityAndConversation() throws Exception {
        String lead = """
                {"newAccount": {"name": "Example Retail Technology Centre", "parentCompany": "Example Retail", "city": "Bengaluru",
                  "websiteDomain": "example-retail.test", "industry": "Retail"},
                 "newContact": {"fullName": "Person Two", "title": "Director, Engineering", "email": "person.two@example-retail.test"},
                 "opportunityName": "React and Java engineers for the store platform", "need": "Six engineers from February",
                 "source": "INBOUND", "sourceDetail": "Email to the sales inbox", "channel": "EMAIL",
                 "message": "We are looking for six engineers to start in February. Can we talk?"}
                """;
        mvc.perform(post("/api/v1/leads").with(user(DELIVERY)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(lead))
            .andExpect(status().isForbidden());
        String r = json(post("/api/v1/leads"), lead).andExpect(status().isCreated())
            .andExpect(jsonPath("$.accountCreated").value(true)).andExpect(jsonPath("$.contactCreated").value(true))
            .andExpect(jsonPath("$.opportunityCreated").value(true)).andReturn().getResponse().getContentAsString();
        long opp = ((Number) JsonPath.read(r, "$.opportunityId")).longValue();
        long conv = ((Number) JsonPath.read(r, "$.conversationId")).longValue();

        mvc.perform(get("/api/v1/opportunities/" + opp).with(user(ADMIN)))
            .andExpect(jsonPath("$.stage").value("LEAD")).andExpect(jsonPath("$.leadSource").value("INBOUND"))
            .andExpect(jsonPath("$.leadSourceDetail").value("Email to the sales inbox"))
            .andExpect(jsonPath("$.decisionMakerName").value("Person Two"));
        assertThat(jdbc.sql("SELECT next_step FROM conversation WHERE id = :id").param("id", conv).query(String.class).single())
            .isEqualTo("Reply to the lead");
        assertThat(jdbc.sql("SELECT opportunity_id FROM conversation WHERE id = :id").param("id", conv).query(Long.class).single())
            .isEqualTo(opp);
        assertThat(jdbc.sql("SELECT summary FROM activity WHERE conversation_id = :id").param("id", conv).query(String.class).single())
            .startsWith("New lead: We are looking for six engineers");

        // The same company and person again: reused, not duplicated.
        json(post("/api/v1/leads"), lead.replace("React and Java engineers for the store platform", "QA pod"))
            .andExpect(jsonPath("$.accountCreated").value(false)).andExpect(jsonPath("$.contactCreated").value(false))
            .andExpect(jsonPath("$.accountId").value(((Number) JsonPath.read(r, "$.accountId")).longValue()));
    }

    @Test
    void attachesToAnOpenOpportunityAndRecordsItsSource() throws Exception {
        json(post("/api/v1/leads"), """
                {"accountId": %d, "contactId": %d, "opportunityId": %d, "source": "REFERRAL", "sourceDetail": "Introduced by a client",
                 "channel": "REFERRAL", "message": "They want to add a QA engineer to the team."}
                """.formatted(account, contact, opportunity))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.opportunityCreated").value(false))
            .andExpect(jsonPath("$.opportunityId").value(opportunity));
        mvc.perform(get("/api/v1/opportunities/" + opportunity).with(user(ADMIN))).andExpect(jsonPath("$.leadSource").value("REFERRAL"));
        assertThat(jdbc.sql("SELECT COUNT(*) FROM opportunity").query(Integer.class).single()).isEqualTo(1);

        // Problems are listed together.
        json(post("/api/v1/leads"), "{\"message\": \"\"}").andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.problems", Matchers.hasItems("Say where the lead came from.",
                "Choose the company, or add it as a new account.")));
        // And the source can be set on any opportunity.
        json(put("/api/v1/leads/source/" + opportunity), "{\"source\": \"EVENT\", \"detail\": \"Met at a meetup\"}").andExpect(status().isOk());
        mvc.perform(get("/api/v1/opportunities/" + opportunity).with(user(ADMIN))).andExpect(jsonPath("$.leadSource").value("EVENT"));
    }
}
