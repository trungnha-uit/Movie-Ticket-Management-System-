package com.se113.movie_ticket_ms.modules.identity.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class EmailChangeRepository {
    private final JdbcTemplate jdbc;
    public EmailChangeRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Operation(String kind, String hash, String result) {}

    public Optional<Operation> operation(UUID actor, UUID key) {
        return jdbc.query("select operation, payload_hash, result::text from movie_app.email_change_operations where user_id=? and operation_key=?",
            (rs, n) -> new Operation(rs.getString(1), rs.getString(2), rs.getString(3)), actor, key).stream().findFirst();
    }

    public void record(UUID actor, UUID key, String kind, String hash, String result) {
        jdbc.update("insert into movie_app.email_change_operations(user_id,operation_key,operation,payload_hash,result) values (?,?,?,?,?::jsonb)",
            actor, key, kind, hash, result);
    }

    public Optional<IdentityRepository.Challenge> challenge(UUID id) {
        return jdbc.query("select * from movie_app.email_verifications where id=? and purpose='EMAIL_CHANGE'", (rs, n) ->
            new IdentityRepository.Challenge(id, rs.getObject("user_id", UUID.class), rs.getString("target_email"), rs.getString("token_hash"),
                rs.getTimestamp("expires_at").toInstant(), rs.getTimestamp("created_at").toInstant(), rs.getInt("failed_attempts"),
                rs.getTimestamp("consumed_at") != null || rs.getTimestamp("superseded_at") != null), id).stream().findFirst();
    }

    public void issue(UUID id, UUID actor, String target, String hash, Instant now) {
        jdbc.update("update movie_app.email_verifications set superseded_at=? where user_id=? and purpose='EMAIL_CHANGE' and consumed_at is null and superseded_at is null",
            Timestamp.from(now), actor);
        jdbc.update("""
            insert into movie_app.email_verifications(id,user_id,target_email,purpose,token_hash,expires_at,created_at)
            values (?,?,?,'EMAIL_CHANGE',?,?,?)
            """, id, actor, target, hash, Timestamp.from(now.plusSeconds(600)), Timestamp.from(now));
    }

    public void complete(IdentityRepository.Challenge challenge, Instant now) {
        jdbc.update("update movie_app.users set email=?, email_verified_at=? where id=?", challenge.email(), Timestamp.from(now), challenge.userId());
        jdbc.update("update movie_app.email_verifications set consumed_at=? where id=?", Timestamp.from(now), challenge.id());
        // Revocation is distinct from consumption: expired tokens must also be invalidated.
        jdbc.update("update movie_app.password_reset_tokens set revoked_at=? where user_id=? and consumed_at is null and revoked_at is null",
            Timestamp.from(now), challenge.userId());
    }
}
