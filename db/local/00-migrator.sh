#!/bin/sh
# 로컬 PG 첫 기동 때 한 번 실행(docker-entrypoint-initdb.d). 운영 초기화 스크립트와 같은 순서로 만듦
#   1. 마이그레이션 계정(로그인, DB 소유자, CREATEROLE 없음, 슈퍼유저 아님)
#   2. 서비스 역할(NOLOGIN). 로그인 계정은 마이그레이션 뒤 db-logins가 만듦
# MigratedPostgres 테스트 픽스처와 같은 방식
set -eu
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
  -v pw="$LOCAL_DB_PASSWORD" -v db="$POSTGRES_DB" <<'SQL'
CREATE ROLE lufilt_migrator LOGIN PASSWORD :'pw';
ALTER DATABASE :"db" OWNER TO lufilt_migrator;
CREATE ROLE lufilt_pipeline NOLOGIN;
CREATE ROLE lufilt_api NOLOGIN;
SQL
