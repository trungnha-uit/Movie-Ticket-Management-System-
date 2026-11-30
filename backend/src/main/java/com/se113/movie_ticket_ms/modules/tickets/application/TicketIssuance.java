package com.se113.movie_ticket_ms.modules.tickets.application;

import com.se113.movie_ticket_ms.modules.tickets.infrastructure.TicketQrTokens;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class TicketIssuance {
    private final JdbcTemplate jdbc;
    private final TicketQrTokens qr;
    private final String version;
    public TicketIssuance(JdbcTemplate jdbc,TicketQrTokens qr,@Value("${tickets.qr-active-version:}") String version){this.jdbc=jdbc;this.qr=qr;this.version=version;}
    @Transactional(propagation=Propagation.MANDATORY)
    public UUID issue(UUID booking,String customerName,String snapshot){
        var previous=jdbc.query("select id from movie_app.tickets where booking_id=?",(r,n)->r.getObject(1,UUID.class),booking);
        if(!previous.isEmpty())return previous.getFirst();
        var token=qr.issue(version);
        return jdbc.queryForObject("""
            insert into movie_app.tickets(booking_id,qr_token_hash,qr_token_ciphertext,qr_key_version,customer_name_snapshot,ticket_details_snapshot)
            values(?,?,?,?,?,cast(? as jsonb)) returning id
            """,UUID.class,booking,token.hash(),token.ciphertext(),token.keyVersion(),customerName,snapshot);
    }
}
