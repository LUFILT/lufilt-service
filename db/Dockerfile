# 운영 마이그레이션 이미지. PreSync Job이 lufilt_migrator로 실행함
# 공식 Flyway 이미지에 이 커밋의 SQL만 넣음. 버전은 compose와 같게
FROM flyway/flyway:12.11.0
COPY migration/ /flyway/sql/