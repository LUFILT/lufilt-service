package com.lufilt.pipeline.raw.infra;

import com.lufilt.pipeline.raw.application.RawPayloadProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RawPayloadProperties.class)
public class RawConfig {
}
