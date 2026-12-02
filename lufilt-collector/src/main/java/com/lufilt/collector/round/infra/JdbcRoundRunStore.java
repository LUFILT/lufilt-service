package com.lufilt.collector.round.infra;

import com.lufilt.collector.round.application.RoundRunStore;
import com.lufilt.collector.round.domain.Round;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;

/** collection.round_run */
class JdbcRoundRunStore implements RoundRunStore {

    private final JdbcClient jdbc;

    JdbcRoundRunStore(JdbcClient jdbc) {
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
