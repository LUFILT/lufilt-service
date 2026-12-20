plugins {
    java
    alias(libs.plugins.spring.boot)
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    implementation(platform(libs.spring.boot.dependencies))
    implementation(platform(libs.resilience4j.bom))
    implementation(platform(libs.spring.cloud.aws.dependencies))
    implementation(project(":lufilt-messaging"))
    implementation(libs.spring.boot.starter.webmvc)    // 헬스 체크(probe) HTTP용
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.data.jpa)
    implementation(libs.spring.boot.starter.kafka)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.micrometer.tracing.opentelemetry)   // 로그와 호출에 traceId
    implementation(libs.micrometer.tracing.bridge.otel)
    implementation(libs.spring.boot.starter.restclient)   // 외부 API, 내부 API 호출(HTTP Service Client). traceId는 Boot가 자동으로 붙임
    implementation(libs.resilience4j.circuitbreaker)   // 서킷 브레이커(설계 1.6, 1.11). 재시도, 동시 호출 제한은 스프링 코어
    implementation(libs.resilience4j.micrometer)
    implementation(libs.resilience4j.spring.boot4)
    implementation(libs.spring.cloud.aws.starter.s3)   // 원본 페이지 저장(설계 1.5)
    runtimeOnly(libs.aws.sts)
    implementation(libs.shedlock.spring)
    implementation(libs.shedlock.provider.jdbc.template)
    runtimeOnly(libs.postgresql)
    // annotationProcessor 경로는 implementation의 BOM을 물려받지 않아 따로 붙임
    compileOnly(libs.lombok)
    annotationProcessor(platform(libs.spring.boot.dependencies))
    annotationProcessor(libs.lombok)
    annotationProcessor(libs.spring.boot.configuration.processor)   // lufilt.* 설정 자동 완성
    testCompileOnly(libs.lombok)
    testAnnotationProcessor(platform(libs.spring.boot.dependencies))
    testAnnotationProcessor(libs.lombok)

    testImplementation(libs.spring.boot.starter.webmvc.test)
    testImplementation(libs.archunit.junit6)
    testImplementation(testFixtures(project(":db")))   // 마이그레이션한 PG18과 서비스 로그인 계정
    testImplementation(testFixtures(project(":lufilt-messaging")))   // 테스트 Kafka, 서비스 테스트 속성, 왕복 테스트
    testImplementation(libs.awaitility)
    testImplementation(libs.wiremock.standalone)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("-Duser.timezone=UTC")   // 앱 main()과 같이 UTC(테스트는 main을 거치지 않음)
}
