package com.lufilt.pipeline.messaging.application;

import com.lufilt.pipeline.round.domain.PartitionEndOffset;
import com.lufilt.pipeline.round.domain.RoundStatus;

import java.time.Instant;
import java.util.List;

/** round-closed data. 키 roundAt.(arch-1.4) */
public record RoundClosedEvent(Instant roundAt, Instant cutoffAt, RoundStatus status,
                               List<PartitionEndOffset> endOffsets) {}

