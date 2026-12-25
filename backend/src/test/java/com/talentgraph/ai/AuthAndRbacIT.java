package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.*;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.shared.api.*;
import jakarta.servlet.http.Cookie;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@Tag("postgres-it")
@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class AuthAndRbacIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    @Autowired
    AdminPopulationGuard admin;

    @Autowired
    ObjectMapper json;

    @Autowired
    org.flywaydb.core.Flyway flyway;

    final java.util.Queue<UUID> ownedAuditIds = new ConcurrentLinkedQueue<>();
    final String prefix = "it16-" + UUID.randomUUID() + "-";
    final String secret = " " + UUID.randomUUID() + "🌱 ";
    static final String AUTH = "/api/v1/auth/",
        ORIGIN = "http://localhost:5173";

    @BeforeEach
    void dedicatedDatabase() {
        assertThat(db.queryForObject("SELECT current_database()", String.class)).isEqualTo(
            "talentgraph_test"
        );
        assertThat(db.queryForObject("SHOW server_version_num", Integer.class)).isGreaterThanOrEqualTo(
            160000
        );
    }

    @AfterEach
    void removeOwnedFixtures() {
        // Only the schema owner may remove audit fixtures, using the returned event IDs.
        var cleanup = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        for (var id : ownedAuditIds)
            cleanup.update("DELETE FROM audit_event WHERE id=? AND action_type='OFFLINE_ACCOUNT_CHANGE'", id);
        db.update(
            "DELETE FROM session WHERE account_id IN (SELECT id FROM account WHERE login LIKE ?)",
            prefix + "%"
        );
        db.update("DELETE FROM account WHERE login LIKE ?", prefix + "%");
    }

    ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(
            request.with(r -> {
                r.setRemoteAddr(UUID.randomUUID().toString());
                return r;
            })
        );
    }

    MockHttpServletRequestBuilder creds(String route, String login, String password) throws Exception {
        return post(AUTH + route)
            .contentType("application/json")
            .content(json.writeValueAsBytes(Map.of("login", login, "password", password)));
    }

    record Session(String token, Cookie refresh) {}

    Session session(MvcResult result) throws Exception {
        var response = result.getResponse();
        String cookie = response.getHeader("Set-Cookie");
        assertThat(cookie)
            .contains(
                "tg_refresh=",
                "HttpOnly",
                "SameSite=Strict",
                "Path=/api/v1/auth/sessions/refresh",
                "Secure"
            )
            .doesNotContain("Domain=");
        String value = cookie.substring("tg_refresh=".length(), cookie.indexOf(';'));
        return new Session(
            json.readTree(response.getContentAsByteArray()).required("accessToken").asText(),
            new Cookie("tg_refresh", value)
        );
    }

    Session signIn(String login) throws Exception {
        return session(
            send(creds("sessions", login, secret).header("Origin", ORIGIN))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn()
        );
    }

    Session create(String role) throws Exception {
        String login = prefix + role.toLowerCase(Locale.ROOT);
        admin.provision(login, secret, role);
        return signIn(login);
    }

    ResultActions refresh(Cookie cookie) throws Exception {
        return send(post(AUTH + "sessions/refresh").header("Origin", ORIGIN).cookie(cookie));
    }

    ResultActions me(Session s) throws Exception {
        return send(get("/api/v1/me").header("Authorization", "Bearer " + s.token()));
    }

    long epoch() {
        return db.queryForObject(
            "SELECT session_epoch FROM account WHERE login=?",
            Long.class,
            prefix + "candidate"
        );
    }

    @Test
    void registrationLoginAndRevocation() throws Exception {
        String login = prefix + "candidate";
        send(creds("registrations", login, secret))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.role").value("CANDIDATE"));
        send(creds("registrations", login, secret)).andExpect(status().isUnprocessableEntity());
        send(creds("registrations", login + "2", "short")).andExpect(status().isUnprocessableEntity());
        send(
            post(AUTH + "registrations")
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("login", login, "password", secret, "role", "ADMIN")))
        ).andExpect(status().isBadRequest());
        send(creds("sessions", login, secret)).andExpect(status().isForbidden());
        send(creds("sessions", login, secret).header("Origin", "http://foreign.invalid")).andExpect(
            status().isForbidden()
        );
        send(creds("sessions", login, secret.strip()).header("Origin", ORIGIN)).andExpect(
            status().isUnauthorized()
        );
        send(creds("sessions", login + "missing", secret).header("Origin", ORIGIN)).andExpect(
            status().isUnauthorized()
        );
        var s = signIn(login);
        me(s).andExpect(status().isOk());
        send(delete(AUTH + "sessions/current").header("Authorization", "Bearer " + s.token()))
            .andExpect(status().isNoContent())
            .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0")));
        me(s).andExpect(status().isUnauthorized());
        s = signIn(login);
        db.update("UPDATE account SET session_epoch=session_epoch+1 WHERE login=?", login);
        me(s).andExpect(status().isUnauthorized());
        s = signIn(login);
        db.update("UPDATE account SET enabled=false WHERE login=?", login);
        me(s).andExpect(status().isUnauthorized());
        send(creds("sessions", login, secret).header("Origin", ORIGIN)).andExpect(status().isUnauthorized());
    }

    @Test
    void rotationPreservesDeadlineAndReplayCommitsExactlyOnce() throws Exception {
        var first = create("CANDIDATE");
        var second = session(refresh(first.refresh()).andExpect(status().isOk()).andReturn());
        assertThat(
            db.queryForObject(
                """
                SELECT count(DISTINCT expires_at) FROM session JOIN account ON account.id=session.account_id WHERE login=?
                """,
                Integer.class,
                prefix + "candidate"
            )
        ).isOne();
        me(first).andExpect(status().isUnauthorized());
        me(second).andExpect(status().isOk());
        refresh(new Cookie("tg_refresh", "A".repeat(43))).andExpect(status().isUnauthorized());
        assertThat(epoch()).isZero();
        refresh(first.refresh())
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0")));
        refresh(first.refresh()).andExpect(status().isUnauthorized());
        assertThat(epoch()).isOne();
        me(second).andExpect(status().isUnauthorized());
    }

    private <T> List<T> race(Callable<T> left, Callable<T> right) throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return left.call();
            });
            var b = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return right.call();
            });
            return List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
        }
    }

    @Test
    void staleRevokedSessionsCannotInvalidateTheCurrentEpoch() throws Exception {
        var first = create("CANDIDATE");
        var next = session(refresh(first.refresh()).andExpect(status().isOk()).andReturn());
        db.update(
            """
            UPDATE session SET expires_at=clock_timestamp()-interval '1 second'
            WHERE revoked_at IS NOT NULL AND account_id=(SELECT id FROM account WHERE login=?)
            """,
            prefix + "candidate"
        );
        refresh(first.refresh()).andExpect(status().isUnauthorized());
        assertThat(epoch()).isZero();
        me(next).andExpect(status().isOk());
        var last = session(refresh(next.refresh()).andExpect(status().isOk()).andReturn());
        db.update("UPDATE account SET session_epoch=session_epoch+1 WHERE login=?", prefix + "candidate");
        refresh(next.refresh()).andExpect(status().isUnauthorized());
        assertThat(epoch()).isOne();
        me(last).andExpect(status().isUnauthorized());
    }

    @Test
    void simultaneousRefreshInvalidatesTheWinner() throws Exception {
        var original = create("CANDIDATE");
        Callable<MvcResult> consume = () -> refresh(original.refresh()).andReturn();
        var results = race(consume, consume);
        assertThat(results)
            .extracting(r -> r.getResponse().getStatus())
            .containsExactlyInAnyOrder(200, 401);
        var winner = results
            .stream()
            .filter(r -> r.getResponse().getStatus() == 200)
            .findFirst()
            .orElseThrow();
        me(session(winner)).andExpect(status().isUnauthorized());
        assertThat(epoch()).isOne();
    }

    private int disable(UUID id) {
        try {
            ownedAuditIds.add(admin.change(id, "ADMIN", false, "POLICY_VIOLATION"));
            return 204;
        } catch (ApiException error) {
            assertThat(error.code()).isEqualTo(ApiErrorCode.INVALID_STATE);
            return error.code().status();
        }
    }

    @Test
    void concurrentDisablesPreserveOneEnabledAdministrator() throws Exception {
        // Fail visibly if unrelated administrators exist; the fixture must never alter them.
        assertThat(
            db.queryForObject("SELECT count(*) FROM account WHERE role='ADMIN' AND enabled", Integer.class)
        ).isZero();
        var a = admin.provision(prefix + "admin1", secret, "ADMIN");
        var b = admin.provision(prefix + "admin2", secret, "ADMIN");
        assertThat(race(() -> disable(a), () -> disable(b))).containsExactlyInAnyOrder(204, 409);
        assertThat(ownedAuditIds).hasSize(1);
        assertThat(
            db.queryForObject(
                "SELECT reason_code FROM audit_event_redacted WHERE id=?",
                String.class,
                ownedAuditIds.element()
            )
        ).isEqualTo("POLICY_VIOLATION");
        assertThat(
            db.queryForObject(
                "SELECT count(*) FROM account WHERE id IN (?,?) AND enabled",
                Integer.class,
                a,
                b
            )
        ).isOne();
    }

    @Test
    void restoringDisabledAccountRequiresAccessRestored() {
        var id = admin.provision(prefix + "restore", secret, "RECRUITER");
        ownedAuditIds.add(admin.change(id, "RECRUITER", false, "SYNTHETIC_CHECK_FAILED"));
        assertThatExceptionOfType(ApiException.class)
            .isThrownBy(() -> admin.change(id, "RECRUITER", true, "POLICY_VIOLATION"))
            .satisfies(error -> {
                assertThat(error.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);
                assertThat(error.code().status()).isEqualTo(422);
            });
        assertThat(db.queryForObject("SELECT enabled FROM account WHERE id=?", Boolean.class, id)).isFalse();
        ownedAuditIds.add(admin.change(id, "RECRUITER", true, "ACCESS_RESTORED"));
        ownedAuditIds.add(admin.change(id, "CANDIDATE", true, "POLICY_VIOLATION"));
    }

    @Test
    void authorizationPrecedesProfileStateAndLookup() throws Exception {
        String adminPath = "/api/v1/admin/moderation/jobs",
            companyPath = "/api/v1/me/companies",
            profilePath = "/api/v1/profile";
        send(get(adminPath))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
        for (String role : List.of("CANDIDATE", "RECRUITER", "ADMIN")) {
            var s = create(role);
            var denied = switch (role) {
                case "CANDIDATE" -> List.of(adminPath, companyPath);
                case "RECRUITER" -> List.of(adminPath, profilePath);
                default -> List.of(profilePath, companyPath);
            };
            for (var path : denied)
                send(get(path).header("Authorization", "Bearer " + s.token()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
            if (role.equals("CANDIDATE")) send(
                get(profilePath).header("Authorization", "Bearer " + s.token())
            )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));
            if (role.equals("ADMIN")) {
                send(get(adminPath).header("Authorization", "Bearer " + s.token())).andExpect(
                    status().isOk()
                );
                send(get("/api/v1/admin/nonexistent").header("Authorization", "Bearer " + s.token()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
            }
        }
    }
}
