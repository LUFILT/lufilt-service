package com.lufilt.pipeline.round.application;

import com.lufilt.pipeline.round.domain.PartitionEndOffset;

import java.time.Instant;
import java.util.List;

/**
 * Kafka 토픽의 파티션별 끝 오프셋과 토픽 ID(회차 마감, arch-1.4)
 */
public interface  EndOffsetReader {

    /** return: 토픽 순서, 파티션 번호 순서로 */
    List<PartitionEndOffset> read(List<String> topics, Instant cutoffAt);
}
