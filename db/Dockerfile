# 운영 마이그레이션 이미지. PreSync Job이 lufilt_migrator로 실행함
# 빌드 문맥은 ./gradlew :db:installDist 결과(db/build/install/db). lib/에는 Migrate와 Flyway, PostgreSQL 드라이버만 있음
# 공식 Flyway 이미지는 다른 DB 드라이버까지 들어 있고 그 안에 고칠 수 없는 취약점이 섞여 있어 쓰지 않음. 서비스와 같은 JRE를 씀
FROM eclipse-temurin:25-jre
RUN groupadd --system --gid 10001 lufilt \
 && useradd --system --uid 10001 --gid lufilt --no-create-home lufilt
WORKDIR /app
COPY lib/ lib/
USER 10001:10001
ENTRYPOINT ["java", "-cp", "/app/lib/*", "com.lufilt.db.Migrate"]
