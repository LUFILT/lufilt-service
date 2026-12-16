package com.lufilt.pipeline.raw.application;

/**
 * 원본 객체 저장소(S3)
 */
public interface RawObjectStore {
    void put (String objectKey, byte[] gzipped);
}
