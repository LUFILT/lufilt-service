package com.lufilt.pipeline.round.application;

import com.lufilt.messaging.outbox.OutboxWriter;
import com.lufilt.pipeline.collection.application.CollectionRunRepository;
import com.lufilt.pipeline.messaging.application.PipelineTopics;
import com.lufilt.pipeline.messaging.application.RoundClosedEvent;
import com.lufilt.pipeline.raw.application.RawPayloadRepository;
import com.lufilt.pipeline.round.domain.PartitionEndOffset;
import com.lufilt.pipeline.round.domain.Round;
import com.lufilt.pipeline.round.domain.RoundStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * 회차 마감(cutoffAt): 입력 확인, 끝 오프셋 읽기, 한 트랜잭션에 round_run 상태, round_offset, round-closed outbox 저장.
 * 같은 회차를 두 번 마감해도 COLLECTING일 때만 바뀌어 한 번만 저장됨.
 * 설계: docs/design/arch-1.4-round-flow.md
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoundCloserService {

    private static final List<String> INPUT_TOPICS = List.of(PipelineTopics.ITEM_COLLECTED.name(), PipelineTopics.VIDEO_STATS_POLLED.name());
    private final RoundRunRepository roundRuns;
    private final CollectionRunRepository collectionRuns;
    private final RawPayloadRepository rawPayloads;
    private final EndOffsetReader endOffsetReader;
    private final OutboxWriter outbox;
    private final TransactionTemplate transaction;
    private final Clock clock;


    public void close() {
        Round round = Round.containing(clock.instant().minus(Round.CUTOFF_DELAY));
        Instant roundAt = round.roundAt();

        int runningJobs = collectionRuns.countRunning(roundAt);
        int unpublishedPages = rawPayloads.countUnpublished(roundAt);
        RoundStatus status = RoundStatus.closedWith(runningJobs, unpublishedPages);

        List<PartitionEndOffset> endOffsets = endOffsetReader.read(INPUT_TOPICS);
        Instant closedAt = clock.instant();

        transaction.executeWithoutResult(tx -> {
            if (!roundRuns.close(roundAt, status, runningJobs, unpublishedPages, closedAt)) {
                log.info("마감할 회차 없음(이미 마감했거나 시작하지 않음) roundAt={}", roundAt);
                return;
            }
            roundRuns.saveEndOffsets(roundAt, endOffsets);
            outbox.append(PipelineTopics.ROUND_CLOSED.name(), roundAt.toString(), PipelineTopics.ROUND_CLOSED.name(),
                    closedAt, new RoundClosedEvent(roundAt, round.cutoffAt(), status, endOffsets));
            log.info("회차 마감 roundAt={} status={} runningJobs={} unpublishedPages={}",
                    roundAt, status, runningJobs, unpublishedPages);
        });
    }
}
