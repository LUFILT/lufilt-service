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
    implementation(project(":lufilt-messaging"))
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.data.jpa)
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    implementation(libs.spring.boot.starter.kafka)
    implementation(libs.shedlock.spring)
    implementation(libs.shedlock.provider.jdbc.template)
    runtimeOnly(libs.postgresql)

    testImplementation(libs.spring.boot.starter.webmvc.test)
    testImplementation(libs.archunit.junit6)
    testImplementation(testFixtures(project(":db")))   // 마이그레이션한 PG18과 서비스 로그인 계정
    testImplementation(testFixtures(project(":lufilt-messaging")))   // 테스트 Kafka, 서비스 테스트 속성, 왕복 테스트
    testImplementation(libs.awaitility)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("-Duser.timezone=UTC")   // 앱 main()과 같이 UTC(테스트는 main을 거치지 않음)
}
