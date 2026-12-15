package com.lufilt.pipeline;

import com.lufilt.pipeline.common.time.LufiltTime;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class LufiltPipelineApplication {

    public static void main(String[] args) {
        LufiltTime.useUtcAsDefault();   // 시각은 UTC로 통일(DB 세션, 로그 포함)
        SpringApplication.run(LufiltPipelineApplication.class, args);
    }
}
