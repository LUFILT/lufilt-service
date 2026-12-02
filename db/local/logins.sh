#!/bin/sh
# 마이그레이션 뒤 실행(compose의 db-logins). 인프라 방식대로 서비스 로그인 계정을 만들고 역할을 부여함
#   collector_local → lufilt_collector, worker_local → lufilt_worker, api_local → lufilt_api
# 역할은 V1이 만듦. 여러 번 실행해도 됨
set -eu
psql -v ON_ERROR_STOP=1 -v pw="$LOCAL_DB_PASSWORD" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN', login)
FROM (VALUES ('collector_local'), ('worker_local'), ('api_local')) v(login)
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = login) \gexec
ALTER ROLE collector_local PASSWORD :'pw';
ALTER ROLE worker_local PASSWORD :'pw';
ALTER ROLE api_local PASSWORD :'pw';
GRANT lufilt_collector TO collector_local;
GRANT lufilt_worker TO worker_local;
GRANT lufilt_api TO api_local;
SQL
