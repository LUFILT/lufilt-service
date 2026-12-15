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

include("lufilt-messaging", "lufilt-pipeline", "lufilt-api")

// 마이그레이션 SQL(db/migration)과 운영 마이그레이션 실행기(Migrate). 운영 실행은 이 모듈로 만든 이미지를 PreSync Job이 돌림
include("db")
