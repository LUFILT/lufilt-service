package com.lufilt.collector.round.application;

import com.lufilt.collector.round.domain.Round;

/** collection.round_run (JdbcClient) */
public interface RoundRunRepository {

    /** COLLECTING으로 만든다. 이미 있으면 false(같은 회차를 다시 시작해도 한 행) */
    boolean createIfAbsent(Round round);
}
