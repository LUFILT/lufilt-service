package com.lufilt.pipeline.raw.infra;

import com.lufilt.pipeline.raw.application.RawObjectStore;
import com.lufilt.pipeline.raw.application.RawPayloadProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Component
@RequiredArgsConstructor
public class S3RawObjectStore implements RawObjectStore {

    private final S3Client s3Client;
    private final RawPayloadProperties properties;

    @Override
    public void put(String objectKey, byte[] gzipped) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(properties.bucket())
                .key(objectKey)
                .contentType("application/octet-stream")
                .contentEncoding("gzip")
                .build();
        s3Client.putObject(request, RequestBody.fromBytes(gzipped));
    }
}
