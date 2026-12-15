plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "lufilt-service"

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
    }
}

include("lufilt-messaging", "lufilt-collector", "lufilt-worker", "lufilt-api")

// 마이그레이션 SQL(db/migration)을 실제 PG18에 적용해 보는 테스트 전용 모듈. 운영 실행은 PreSync Job의 Flyway 이미지
include("db")
