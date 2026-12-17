package com.codewalnut.bd.admin;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.codewalnut.bd.shared.Role;

/** Admins add people before their first sign-in, with roles. People are fictional. */
@SpringBootTest
@ActiveProfiles("test")
class AddUserIntegrationTest {

    static final String ADMIN = "admin@example-gcc.test";
    static final String SALES = "sales.person@example-gcc.test";

    @Autowired WebApplicationContext context;
    @Autowired JdbcClient jdbc;
    @Autowired UserDirectory users;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        TestData.clear(jdbc);
        long admin = users.recordSignIn(ADMIN, "Admin Person").id();
        users.setRoles(users.recordSignIn(SALES, "Sales Person").id(), EnumSet.of(Role.ACCOUNT_EXECUTIVE), admin);
    }

    ResultActions add(String who, String body) throws Exception {
        return mvc.perform(post("/api/v1/admin/users").with(user(who)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void anAdminAddsSomeoneWithRolesBeforeTheyFirstSignIn() throws Exception {
        add(ADMIN, "{\"name\": \"New Person\", \"email\": \" New.Person@Example-GCC.test \", \"roles\": [\"ADMIN\", \"BD_LEAD\"]}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value("new.person@example-gcc.test"))
            .andExpect(jsonPath("$.name").value("New Person"))
            .andExpect(jsonPath("$.roles", Matchers.containsInAnyOrder("ADMIN", "BD_LEAD")))
            .andExpect(jsonPath("$.lastLoginAt").doesNotExist());
        // On first sign-in they already have their roles.
        org.assertj.core.api.Assertions.assertThat(users.recordSignIn("new.person@example-gcc.test", "New Person").roles())
            .containsExactlyInAnyOrder(Role.ADMIN, Role.BD_LEAD);
        add(ADMIN, "{\"name\": \"Again\", \"email\": \"new.person@example-gcc.test\", \"roles\": [\"DELIVERY\"]}")
            .andExpect(status().isConflict());
    }

    @Test
    void onlyAdminsAddPeopleFromTheAllowedDomainWithARole() throws Exception {
        add(SALES, "{\"name\": \"X\", \"email\": \"x@example-gcc.test\", \"roles\": [\"ADMIN\"]}").andExpect(status().isForbidden());
        add(ADMIN, "{\"name\": \"\", \"email\": \"someone@elsewhere.test\", \"roles\": []}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.problems", Matchers.containsInAnyOrder("Enter the person's name.",
                "Only example-gcc.test addresses can sign in to BeeDi.", "Tick at least one role.")));
    }
}
