package com.lufilt.collector.round.infra;

import com.lufilt.collector.round.application.RoundRunRepository;
import com.lufilt.collector.round.domain.Round;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;

/** collection.round_run */
@Repository
class JdbcRoundRunRepository implements RoundRunRepository {

    private final JdbcClient jdbc;

    JdbcRoundRunRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean createIfAbsent(Round round) {
        return jdbc.sql("""
                        INSERT INTO collection.round_run (round_at, cutoff_at, status)
                        VALUES (:roundAt, :cutoffAt, 'COLLECTING')
                        ON CONFLICT (round_at) DO NOTHING""")
                .param("roundAt", Timestamp.from(round.roundAt()))
                .param("cutoffAt", Timestamp.from(round.cutoffAt()))
                .update() == 1;
    }
}
