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
    implementation(project(":lufilt-common"))
    implementation(libs.spring.boot.starter.webmvc)    // 헬스 체크(probe) HTTP용
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.kafka)
    implementation(libs.shedlock.spring)
    implementation(libs.shedlock.provider.jdbc.template)
    runtimeOnly(libs.postgresql)

    testImplementation(libs.spring.boot.starter.webmvc.test)
    testImplementation(libs.archunit.junit6)
    testImplementation(testFixtures(project(":db")))   // 마이그레이션한 PG18과 서비스 로그인 계정
    testImplementation(testFixtures(project(":lufilt-common")))   // 테스트 Kafka, 서비스 테스트 속성, 왕복 테스트
    testImplementation(libs.awaitility)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("-Duser.timezone=UTC")   // 앱 main()과 같이 UTC(테스트는 main을 거치지 않음)

    // 외부 API 실제 호출 테스트용 키(YOUTUBE_API_KEY 등)를 루트 .env에서 환경 변수로 넘김.
    // 파일이 없거나(CI) 값이 비면 넘기지 않아 그 테스트는 건너뜀(@EnabledIfEnvironmentVariable). 값은 출력하지 않음
    val dotEnv = rootProject.file(".env")
    if (dotEnv.isFile) {
        dotEnv.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains('=') }
            .map { it.split('=', limit = 2).let { (k, v) -> k.trim() to v.trim().removeSurrounding("\"") } }
            .filter { (_, v) -> v.isNotEmpty() }
            .forEach { (k, v) -> environment(k, v) }
    }
}
