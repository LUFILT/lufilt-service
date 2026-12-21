package com.lufilt.pipeline.round.domain;

import java.util.UUID;

/** round_offset 한 행. endOffset은 다음에 쓸 오프셋(마지막 메시지 + 1). topicId는 토픽을 다시 만들면 바뀜 */
public record PartitionEndOffset(String topic, int partition, UUID topicId, long endOffset) {
}
