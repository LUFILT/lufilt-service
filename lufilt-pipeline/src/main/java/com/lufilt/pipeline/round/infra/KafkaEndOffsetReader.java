package com.lufilt.pipeline.round.infra;

import com.lufilt.pipeline.round.application.EndOffsetReader;
import com.lufilt.pipeline.round.domain.PartitionEndOffset;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.Uuid;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class KafkaEndOffsetReader implements EndOffsetReader {

    private final KafkaAdmin kafkaAdmin;

    /**
     * 회차 마감 시점의 토픽별 파티션 끝 오프셋을 조회한다.
     * @param topics
     * @return
     */
    @Override
    public List<PartitionEndOffset> read(List<String> topics, Instant cutoffAt) {
        int timeoutSeconds = kafkaAdmin.getOperationTimeout();

        try (AdminClient admin = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {

            // 토픽 ID와 파티션 정보
            Map<String, TopicDescription> topicDescriptions = admin.describeTopics(topics)
                    .allTopicNames().get(timeoutSeconds, TimeUnit.SECONDS);


            //  맨 끝을 먼저 읽음
            Map<TopicPartition, Long> latestOffsets = listOffsets(admin,createOffsetRequests(topics, topicDescriptions, OffsetSpec.latest()), timeoutSeconds);
            Map<TopicPartition, Long> cutoffOffsets = listOffsets(admin,createOffsetRequests(topics, topicDescriptions, OffsetSpec.forTimestamp(cutoffAt.toEpochMilli())),timeoutSeconds);

            return toPartitionEndOffsets(topics, topicDescriptions, selectEndOffsets(latestOffsets, cutoffOffsets));

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Kafka 끝 오프셋 조회 중단 topics=" + topics, e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Kafka 끝 오프셋 조회 실패 topics=" + topics, e);
        }
    }

    /**
     * 각 토픽의 모든 파티션에 대해 최신 오프셋 조회 요청을 생성
     * @param topics
     * @param topicDescriptions
     * @return
     */
    private Map<TopicPartition, OffsetSpec> createOffsetRequests(List<String> topics, Map<String, TopicDescription> topicDescriptions, OffsetSpec offsetSpec) {
        Map<TopicPartition, OffsetSpec> offsetRequests = new HashMap<>();
        for (String topic : topics) {
            TopicDescription description = topicDescriptions.get(topic);

            for (TopicPartitionInfo partition : description.partitions()) {
                TopicPartition topicPartition = new TopicPartition(topic, partition.partition());
                offsetRequests.put(topicPartition, offsetSpec);
            }
        }
        return offsetRequests;
    }

    /**
     * Kafka 조회 결과를 회차 마감에 사용할 도메인 객체로 변환
     * @param topics
     * @param topicDescriptions
     * @param endOffsets
     * @return
     */
    private List<PartitionEndOffset> toPartitionEndOffsets(List<String> topics, Map<String, TopicDescription> topicDescriptions, Map<TopicPartition, Long> endOffsets) {
        List<PartitionEndOffset> result = new ArrayList<>(endOffsets.size());

        for (String topic : topics) {
            TopicDescription description = topicDescriptions.get(topic);
            UUID topicId = toUuid(description.topicId());

            for (TopicPartitionInfo partition : description.partitions()) {
                int partitionId = partition.partition();
                TopicPartition topicPartition = new TopicPartition(topic, partitionId);
                long endOffset = endOffsets.get(topicPartition);

                result.add(new PartitionEndOffset(topic, partitionId, topicId, endOffset));
            }
        }
        return result;
    }

    //Kafka Uuid를 PostgreSQL UUID 컬럼에 저장할 java.util.UUID로 변환
    private static UUID toUuid(Uuid kafkaUuid) {
        return new UUID(kafkaUuid.getMostSignificantBits(), kafkaUuid.getLeastSignificantBits());
    }

    private Map<TopicPartition, Long> listOffsets(AdminClient admin, Map<TopicPartition, OffsetSpec> requests, int timeoutSeconds) throws InterruptedException, ExecutionException, TimeoutException {
        return admin.listOffsets(requests)
                .all().get(timeoutSeconds, TimeUnit.SECONDS)
                .entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().offset()));
    }

    /** 마감 시각 이후 메시지가 없는 파티션은 -1로 오므로 맨 끝을 씀 */
    private Map<TopicPartition, Long> selectEndOffsets(Map<TopicPartition, Long> latestOffsets, Map<TopicPartition, Long> cutoffOffsets) {
        Map<TopicPartition, Long> endOffsets = new HashMap<>(latestOffsets);
        for (Map.Entry<TopicPartition, Long> cutoff : cutoffOffsets.entrySet()) {
            if (cutoff.getValue() >= 0) {
                endOffsets.put(cutoff.getKey(), cutoff.getValue());
            }
        }
        return endOffsets;
    }
}