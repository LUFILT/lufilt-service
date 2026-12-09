# 서비스 3개 공통 이미지. 빌드 문맥에는 서비스 bootJar 하나(app.jar)만 넣음 (backend-image 워크플로)
# JVM 메모리 옵션은 서비스마다 달라 매니페스트의 JAVA_TOOL_OPTIONS로 줌 (설계 arch-1.3)

# 1. jar를 계층별로 풀어 놓음. 의존성 계층은 거의 바뀌지 않으므로 다음 푸시 때 다시 받지 않음
FROM eclipse-temurin:25-jre AS extract
WORKDIR /build
COPY app.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --destination extracted

# 2. 실행 이미지. 잘 안 바뀌는 계층부터 복사
FROM eclipse-temurin:25-jre
RUN groupadd --system --gid 10001 lufilt \
 && useradd --system --uid 10001 --gid lufilt --no-create-home lufilt
WORKDIR /app
COPY --from=extract /build/extracted/dependencies/ ./
COPY --from=extract /build/extracted/spring-boot-loader/ ./
COPY --from=extract /build/extracted/snapshot-dependencies/ ./
COPY --from=extract /build/extracted/application/ ./
USER 10001:10001
ENTRYPOINT ["java", "-jar", "app.jar"]