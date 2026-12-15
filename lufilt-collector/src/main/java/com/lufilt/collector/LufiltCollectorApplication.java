package com.lufilt.collector;

import com.lufilt.messaging.time.LufiltTime;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class LufiltCollectorApplication {

    public static void main(String[] args) {
        LufiltTime.useUtcAsDefault();   // 시각은 UTC로 통일(DB 세션, 로그 포함)
        SpringApplication.run(LufiltCollectorApplication.class, args);
    }
}
