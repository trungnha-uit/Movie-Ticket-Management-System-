package com.se113.movie_ticket_ms.modules.booking.infrastructure;

import com.se113.movie_ticket_ms.modules.booking.application.HoldExpiration;
import java.util.UUID;
import org.slf4j.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;

@Configuration
@EnableScheduling
@org.springframework.context.annotation.Profile("!recovery")
@ConditionalOnProperty(name="booking.expiration.enabled",havingValue="true",matchIfMissing=true)
public class HoldExpirationWorker {
    private static final Logger LOG=LoggerFactory.getLogger(HoldExpirationWorker.class);
    private final SeatHoldRepository repository;
    private final HoldExpiration expiration;
    private UUID cursor;
    public HoldExpirationWorker(SeatHoldRepository repository,HoldExpiration expiration){this.repository=repository;this.expiration=expiration;}
    @Scheduled(fixedDelayString="${booking.expiration.poll-ms:5000}",initialDelayString="${booking.expiration.initial-delay-ms:10000}")
    public void sweep(){
        var ids=repository.expiredCandidates(cursor);
        if(ids.isEmpty()){cursor=null;return;}
        for(var id:ids){
            try {expiration.expire(id);}catch(RuntimeException ex){LOG.warn("Hold expiration failed for {}; will retry on the next scan ({})",id,ex.getClass().getSimpleName());}
            cursor=id;
        }
    }
}
