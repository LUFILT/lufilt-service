// 플러그인 버전만 여기서 한 번 불러옴. 모듈 설정은 각 모듈 build 파일에 직접 적음(루트에서 주입하지 않음)
plugins {
    alias(libs.plugins.spring.boot) apply false
}
