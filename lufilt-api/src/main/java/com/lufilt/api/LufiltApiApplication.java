package com.lufilt.api;

import com.lufilt.api.common.time.LufiltTime;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class LufiltApiApplication {

    public static void main(String[] args) {
        LufiltTime.useUtcAsDefault();   // 시각은 UTC로 통일(DB 세션, 로그 포함)
        SpringApplication.run(LufiltApiApplication.class, args);
    }
}
