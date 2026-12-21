package com.lufilt.pipeline.raw.application;

import com.lufilt.pipeline.collection.application.FetchResult;
import com.lufilt.pipeline.collection.domain.Platform;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

/**
 * 원본 페이지 저장(설계 1.5). 행을 먼저 커밋(PENDING)하고 S3에 올린 뒤 STORED.
 * 행이 먼저라 행 없는 객체는 생기지 않음. S3에서 실패하면 PENDING이 남고 복구 작업이 처리함.
 * 트랜잭션 밖에서 부름(store는 NEVER로 강제)
 */
@Service
@RequiredArgsConstructor
public class RawPayloadService {

    /** 객체 키의 날짜 경로. 시각은 UTC로 통일 */
    private static final DateTimeFormatter DAY_PATH = DateTimeFormatter.ofPattern("yyyy/MM/dd").withZone(ZoneOffset.UTC);

    private final RawPayloadRepository payloads;
    private final RawObjectStore objects;
    private final RawPayloadProperties properties;
    private final Clock clock;

    /**
     * 트랜잭션 안에서 부르면 바로 실패함(NEVER). 행을 먼저 커밋해야 하고, S3 호출 중 DB 연결을 잡지 않기 위함
     *
     * @return payload_id. 페이지 항목을 모두 발행한 뒤 PUBLISHED로 바꿀 때 씀
     */
    @Transactional(propagation = Propagation.NEVER)
    public UUID store(UUID runId, int pageNo, Platform platform, FetchResult page, int itemCount) {
        byte[] gzipped = gzip(page.body());
        String objectKey = "raw/%s/%s/%s-%d.json.gz".formatted(platform.name().toLowerCase(Locale.ROOT), DAY_PATH.format(page.collectedAt()), runId, pageNo);
        UUID payloadId = payloads.insertPending(runId, pageNo, objectKey, sha256(gzipped), itemCount, page.collectedAt(), page.collectedAt().plus(properties.retention()));
        objects.put(objectKey, gzipped);
        payloads.markStored(payloadId);
        return payloadId;
    }

    /** 페이지 항목을 모두 발행해 ACK를 받은 뒤 부름. 발행이 실패하면 STORED로 남고 복구 작업이 다시 발행함(설계 1.5) */
    public void markPublished(UUID payloadId) {
        payloads.markPublished(payloadId, clock.instant());
    }

    private static byte[] gzip(byte[] body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
            gzip.write(body);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /** 복구 작업이 S3 객체와 비교하는 값. S3에 올린 gzip 바이트의 해시 */
    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK에 SHA-256이 없음", e);
        }
    }
}