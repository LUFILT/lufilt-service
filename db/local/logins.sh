#!/bin/sh
# 마이그레이션 뒤 실행(compose의 db-logins). 인프라 방식대로 서비스 로그인 계정을 만들고 역할을 부여함
#   pipeline_local → lufilt_pipeline, api_local → lufilt_api
# 역할은 PG 초기화(00-migrator.sh)가 만듦. 여러 번 실행해도 됨
set -eu
psql -v ON_ERROR_STOP=1 -v pw="$LOCAL_DB_PASSWORD" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN', login)
FROM (VALUES ('pipeline_local'), ('api_local')) v(login)
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = login) \gexec
ALTER ROLE pipeline_local PASSWORD :'pw';
ALTER ROLE api_local PASSWORD :'pw';
GRANT lufilt_pipeline TO pipeline_local;
GRANT lufilt_api TO api_local;
SQL
