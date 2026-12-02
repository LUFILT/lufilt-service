#!/bin/sh
# 로컬 PG 첫 기동 때 한 번 실행(docker-entrypoint-initdb.d). 운영 인프라처럼 마이그레이션 계정을 만들고 DB 소유자로 둠
# (MigratedPostgres 테스트 픽스처와 같은 방식: 로그인, CREATEROLE, 슈퍼유저 아님)
set -eu
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
  -v pw="$LOCAL_DB_PASSWORD" -v db="$POSTGRES_DB" <<'SQL'
CREATE ROLE lufilt_migrator LOGIN CREATEROLE PASSWORD :'pw';
ALTER DATABASE :"db" OWNER TO lufilt_migrator;
SQL
