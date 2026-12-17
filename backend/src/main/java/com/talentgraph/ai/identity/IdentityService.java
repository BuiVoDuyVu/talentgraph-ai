package com.talentgraph.ai.identity;

import static com.talentgraph.ai.identity.AccessTokens.*;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class IdentityService {

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final Passwords passwords;
    private final SecureRandom random = new SecureRandom();

    IdentityService(@Lazy JdbcTemplate db, @Lazy PlatformTransactionManager manager, Passwords passwords) {
        this.db = db;
        this.tx = new TransactionTemplate(manager);
        this.passwords = passwords;
    }

    record Account(Actor actor, long epoch, boolean enabled, String digest) {}

    record Issued(Principal principal, Instant deadline, String verifier) {}

    private record Session(UUID id, long epoch, Instant deadline, boolean revoked, boolean live) {}

    private Account account(ResultSet r, int index) throws SQLException {
        return new Account(
            new Actor(r.getObject("id", UUID.class), Role.valueOf(r.getString("role"))),
            r.getLong("session_epoch"),
            r.getBoolean("enabled"),
            r.getString("password_digest")
        );
    }

    Actor register(String login, String password) {
        Passwords.validate(password, 12);
        var id = UUID.randomUUID();
        try {
            db.update(
                "INSERT INTO account(id,login,password_digest,role) VALUES (?,?,?,'CANDIDATE')",
                id,
                Passwords.login(login),
                passwords.hash(password)
            );
        } catch (DuplicateKeyException duplicate) {
            throw Passwords.invalid();
        }
        return new Actor(id, Role.CANDIDATE);
    }

    Issued login(String login, String password) {
        Passwords.validate(password, 1);
        var before = db
            .query("SELECT * FROM account WHERE login=?", this::account, login)
            .stream()
            .findFirst()
            .orElse(null);
        if (
            !passwords.matches(password, before == null ? null : before.digest()) ||
            before == null ||
            !before.enabled()
        ) throw denied();
        String upgrade = passwords.needsUpgrade(before.digest()) ? passwords.hash(password) : null;
        return tx.execute(status -> {
            var current = lockAccount(before.actor().accountId());
            if (!current.enabled() || !current.digest().equals(before.digest())) throw denied();
            if (upgrade != null) db.update(
                "UPDATE account SET password_digest=?,updated_at=clock_timestamp() WHERE id=?",
                upgrade,
                current.actor().accountId()
            );
            return insert(current, null);
        });
    }

    private Account lockAccount(UUID id) {
        return db
            .query("SELECT * FROM account WHERE id=? FOR UPDATE", this::account, id)
            .stream()
            .findFirst()
            .orElseThrow(AccessTokens::denied);
    }

    private Issued insert(Account a, Instant deadline) {
        var bytes = new byte[32];
        random.nextBytes(bytes);
        String verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        UUID sid = UUID.randomUUID();
        var expiry = db.queryForObject(
            """
            INSERT INTO session(id,account_id,verifier_digest,epoch_at_issue,expires_at)
            VALUES (?,?,?,?,coalesce(?::timestamptz,clock_timestamp()+interval '168 hours')) RETURNING expires_at
            """,
            Timestamp.class,
            sid,
            a.actor().accountId(),
            digest(bytes),
            a.epoch(),
            deadline == null ? null : Timestamp.from(deadline)
        );
        return new Issued(new Principal(a.actor(), sid, a.epoch()), expiry.toInstant(), verifier);
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    Issued refresh(String verifier) {
        if (verifier == null || !verifier.matches("[A-Za-z0-9_-]{43}")) throw denied();
        byte[] bytes = Base64.getUrlDecoder().decode(verifier);
        if (!Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(verifier)) throw denied();
        String hash = digest(bytes);
        var issued = tx.execute(status -> {
            UUID owner = db
                .queryForList("SELECT account_id FROM session WHERE verifier_digest=?", UUID.class, hash)
                .stream()
                .findFirst()
                .orElseThrow(AccessTokens::denied);
            var a = lockAccount(owner);
            var s = db
                .query(
                    """
                    SELECT id,epoch_at_issue,expires_at,revoked_at IS NOT NULL,expires_at>clock_timestamp()
                    FROM session WHERE verifier_digest=? AND account_id=? FOR UPDATE
                    """,
                    (r, i) ->
                        new Session(
                            r.getObject(1, UUID.class),
                            r.getLong(2),
                            r.getTimestamp(3).toInstant(),
                            r.getBoolean(4),
                            r.getBoolean(5)
                        ),
                    hash,
                    owner
                )
                .stream()
                .findFirst()
                .orElseThrow(AccessTokens::denied);
            if (!a.enabled() || a.epoch() != s.epoch() || !s.live()) throw denied();
            if (s.revoked()) {
                db.update(
                    "UPDATE account SET session_epoch=session_epoch+1,updated_at=clock_timestamp() WHERE id=?",
                    owner
                );
                return null; // Commit replay invalidation before reporting the generic failure.
            }
            db.update("UPDATE session SET revoked_at=clock_timestamp() WHERE id=?", s.id());
            return insert(a, s.deadline());
        });
        if (issued == null) throw denied();
        return issued;
    }

    private static final String LIVE = """
        SELECT s.id FROM session s JOIN account a ON a.id=s.account_id
        WHERE s.id=? AND a.id=? AND s.revoked_at IS NULL AND s.expires_at>clock_timestamp()
        AND a.enabled AND s.epoch_at_issue=a.session_epoch AND a.session_epoch=? AND a.role=?
        """;

    void requireLive(Principal p) {
        requireLive(p.sid(), p.actor().accountId(), p.epoch(), p.actor().role().name());
    }

    void requireLive(AuthenticatedPrincipal principal) {
        requireLive(principal.sessionId(), principal.accountId(), principal.epoch(), principal.role().name());
    }

    private void requireLive(UUID sessionId, UUID accountId, long epoch, String role) {
        if (db.queryForList(LIVE, UUID.class, sessionId, accountId, epoch, role).isEmpty()) throw denied();
    }

    void requireProfile(Principal p) {
        if (
            db
                .queryForList(
                    "SELECT id FROM profile WHERE account_id=? AND revoked_at IS NULL",
                    UUID.class,
                    p.actor().accountId()
                )
                .isEmpty()
        ) throw new com.talentgraph.ai.shared.api.ApiException(
            com.talentgraph.ai.shared.api.ApiErrorCode.INVALID_STATE,
            null
        );
    }

    void logout(Principal p) {
        tx.executeWithoutResult(status -> {
            db.queryForList("SELECT id FROM account WHERE id=? FOR SHARE", UUID.class, p.actor().accountId());
            db.queryForList("SELECT id FROM session WHERE id=? FOR UPDATE", UUID.class, p.sid());
            requireLive(p);
            db.update("UPDATE session SET revoked_at=clock_timestamp() WHERE id=?", p.sid());
        });
    }
}
