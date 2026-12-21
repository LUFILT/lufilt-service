package com.lufilt.pipeline.quota.infra;

import com.lufilt.pipeline.quota.application.QuotaProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(QuotaProperties.class)
public class QuotaConfig {
}
