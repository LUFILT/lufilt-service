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
    public List<PartitionEndOffset> read(List<String> topics) {
        int timeoutSeconds = kafkaAdmin.getOperationTimeout();

        try (AdminClient admin = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {

            // 토픽 ID와 파티션 정보
            Map<String, TopicDescription> topicDescriptions = admin.describeTopics(topics)
                    .allTopicNames().get(timeoutSeconds, TimeUnit.SECONDS);

            Map<TopicPartition, OffsetSpec> offsetRequests = createOffsetRequests(topics, topicDescriptions);

            // 모든 파티션의 끝 오프셋을 한 번에 조회하고 오프셋 숫자만 남김
            Map<TopicPartition, Long> endOffsets = admin.listOffsets(offsetRequests)
                    .all().get(timeoutSeconds, TimeUnit.SECONDS)
                    .entrySet().stream()
                    .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().offset()));

            return toPartitionEndOffsets(topics, topicDescriptions, endOffsets);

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
    private Map<TopicPartition, OffsetSpec> createOffsetRequests(List<String> topics, Map<String, TopicDescription> topicDescriptions) {
        Map<TopicPartition, OffsetSpec> offsetRequests = new HashMap<>();
        for (String topic : topics) {
            TopicDescription description = topicDescriptions.get(topic);

            for (TopicPartitionInfo partition : description.partitions()) {
                TopicPartition topicPartition = new TopicPartition(topic, partition.partition());
                offsetRequests.put(topicPartition, OffsetSpec.latest());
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
}