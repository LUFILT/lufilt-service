-- LUFILT V1__init.sql · PostgreSQL 18 · 시스템 설계서 기준
-- 스키마 소유: collection(lufilt-collector) / discovery·signal·analysis(lufilt-worker)
--             query·account·admin·billing(lufilt-api)
-- FK 규칙: 다른 서비스가 소유한 데이터에는 FK를 걸지 않고 ID만 저장한다(서비스별 배포, 보관 기한 차이, DB 분리 대비).
--   같은 서비스가 소유한 테이블 사이에는 스키마가 달라도 FK를 건다. 소유자가 같아야 하는 참조는 부모에 (ID, 소유자) UNIQUE를 두고
--   (ID, 소유자) 복합 FK로 건다. 같은 서비스 안에서 FK 없이 두는 컬럼은 그 자리에 이유를 적는다(설계서 3.3 표와 같음).
-- 다른 서비스의 데이터는 그 서비스가 공개한 조회 뷰(이름 끝 _v1)로만 읽는다. 테이블 권한은 주지 않고 뷰 권한만 준다(파일 끝).
-- 이 파일은 객체를 소유한 마이그레이션 계정(lufilt_migrator)으로만 실행한다. 앱 계정에는 DDL 권한이 없다.
-- 스키마는 업무 스키마 8개(아래)와 Spring Batch 메타 스키마 1개(batch). 업무 DDL 원본은 이 파일 하나다.
--   V2는 Spring Batch 제공 DDL에 batch 스키마 생성과 lufilt_worker 권한을 더한 것이다. 이후 변경은 V3부터
-- 새로 만드는 행 ID(대리 키)는 uuid이고 기본값은 PostgreSQL 18 내장 uuidv7()(시간순)이다. 순번(IDENTITY)은 쓰지 않는다.
--   외부 ID·시각·코드가 키인 표는 그 값을 기본 키로 쓴다(예: source_item (platform, external_id), tracked_channel (channel_id)).
--   일 파티션 테이블(video_stat, round_metric, round_topic_input, assessment)은 파티션 키로 시작하는 복합 기본 키를 쓴다.
--   V2 Spring Batch 메타 테이블의 시퀀스는 외부에 노출하지 않아 예외다.
--   UUIDv7은 생성 순서와 커밋 순서가 다를 수 있어 순서 커서로 쓰지 않는다. 같은 행 잠금 안에서만 만드는 ID
--   (지갑 잠금 아래의 원장, 프로젝트 행 잠금 아래의 버전)는 커밋 순서와 같아 정렬에 써도 된다.
-- 값 목록이 정해진 상태·종류 컬럼은 CHECK로 막는다. 값을 추가하면 Flyway로 CHECK를 바꾼다.
-- 보관 기한은 업무 기준 시각(회차 시각, 게시 시각, 생성 시각)으로 정한다. 생성 시각이 기준인 테이블은
--   같은 값인 UUIDv7 키 범위로 지운다. 예: event_id < (SELECT uuidv7(interval '-3 days'))
--   uuidv7()은 VOLATILE이라 그대로 비교하면 Seq Scan이 된다. 서브쿼리로 감싸 한 번만 계산해야 인덱스를 탄다
-- 시각 이름: published_at(콘텐츠 게시, occurredAt), collected_at(수집기가 응답을 받은 시각), round_at(회차),
--   cutoff_at(회차 입력 마감 = round_at + 5분). 회차 배정은 collected_at < cutoff_at으로 정하고 재처리해도 바꾸지 않는다.
-- 구간 비교는 15분 회차끼리 정확히 한다(R과 R − P). 정각으로 내리지 않는다.
-- 쓰기를 줄이는 규칙(설계서 3.6): 자주 바뀌는 컬럼에는 인덱스를 두지 않고(HOT 갱신), 큰 jsonb는 lz4로 압축한다

CREATE SCHEMA IF NOT EXISTS collection;
CREATE SCHEMA IF NOT EXISTS discovery;
CREATE SCHEMA IF NOT EXISTS signal;
CREATE SCHEMA IF NOT EXISTS analysis;
CREATE SCHEMA IF NOT EXISTS query;
CREATE SCHEMA IF NOT EXISTS account;
CREATE SCHEMA IF NOT EXISTS admin;
CREATE SCHEMA IF NOT EXISTS billing;

-- =====================================================================
-- 공통: outbox·소비 기록·ShedLock (서비스마다 자기 스키마 하나에 둔다)
-- outbox에 넣는 트랜잭션이 pg_notify('outbox_' || 스키마)로 발행기를 깨운다. 놓친 알림은 10초 주기 확인으로 보완
-- 발행 완료(published_at)는 브로커 ACK(acks=all)를 받은 뒤에만 기록한다
-- 소비는 한 트랜잭션에서 processed_event 기록(이미 있으면 건너뜀) → 업무 데이터 변경 → 후속 outbox 저장 → 커밋,
--   그다음 Kafka 오프셋을 커밋한다. 이 토픽들은 레코드 리스너와 재시도 토픽(@RetryableTopic, 1분·10분, DLT)을 쓴다
-- 건수가 가장 많은 수집 토픽은 묶음 리스너로 읽는다. processed_event 대신 analysis.consumer_offset에 위치를 남기고
--   실패 건은 analysis.failed_event에 넣어 DB에서 재시도한다(묶음 리스너는 @RetryableTopic을 쓸 수 없음)
-- 수집 항목·영상 통계 이벤트는 outbox를 거치지 않는다 (collection.raw_payload 참고)
-- =====================================================================
CREATE FUNCTION public.lufilt_create_messaging_tables(s text) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
  EXECUTE format($f$
    CREATE TABLE %1$I.outbox_event (
      event_id      uuid         PRIMARY KEY DEFAULT uuidv7(),
      topic         varchar(100) NOT NULL,          -- Kafka 토픽
      message_key   varchar(100) NOT NULL,          -- 파티션 키
      payload       jsonb        NOT NULL,          -- 이벤트 봉투 (eventId, type, occurredAt, data)
      created_at    timestamptz  NOT NULL DEFAULT now(),
      claimed_by    varchar(64),                    -- 발행기 선점
      claimed_until timestamptz,
      published_at  timestamptz                     -- 발행 완료분은 3일 뒤 키 범위로 삭제
    ) WITH (autovacuum_vacuum_scale_factor = 0.02, autovacuum_analyze_scale_factor = 0.05);
    CREATE INDEX ix_outbox_pending ON %1$I.outbox_event (created_at) WHERE published_at IS NULL;
    CREATE TABLE %1$I.processed_event (
      consumer_group varchar(60) NOT NULL,
      event_id       uuid        NOT NULL,
      processed_at   timestamptz NOT NULL DEFAULT now(),
      PRIMARY KEY (consumer_group, event_id)   -- 7일 뒤 consumer_group별 event_id 범위로 삭제
    );
    CREATE TABLE %1$I.shedlock (
      name       varchar(64)  PRIMARY KEY,
      lock_until timestamptz  NOT NULL,
      locked_at  timestamptz  NOT NULL,
      locked_by  varchar(255) NOT NULL
    )$f$, s);
END $$;

SELECT public.lufilt_create_messaging_tables(s)
  FROM unnest(ARRAY['collection', 'analysis', 'account']) AS s;
DROP FUNCTION public.lufilt_create_messaging_tables(text);

-- =====================================================================
-- collection (lufilt-collector): 회차·수집 기록·추적 채널·WebSub
-- =====================================================================
CREATE TABLE collection.round_run (
  round_at   timestamptz PRIMARY KEY,            -- 회차 시작 (KST 00·15·30·45분)
  cutoff_at  timestamptz NOT NULL,               -- 입력 마감(round_at + 5분). 이 시각 전에 수집한 이벤트만 이 회차 입력
  status     varchar(12) NOT NULL,               -- COLLECTING, CLOSED, PARTIAL
  started_at timestamptz NOT NULL DEFAULT now(),
  closed_at  timestamptz,
  detail     jsonb,                              -- 작업별 건수, 실패한 카테고리
  coverage   jsonb,                              -- 표본: 추적 채널 수, 수집한 차트 카테고리, 활성 해시태그
  CONSTRAINT ck_round_aligned CHECK (extract(epoch FROM round_at)::bigint % 900 = 0),
  CONSTRAINT ck_round_cutoff CHECK (cutoff_at > round_at),
  CONSTRAINT ck_round_status CHECK (status IN ('COLLECTING', 'CLOSED', 'PARTIAL'))
);

-- 마감(cutoff_at) 때 수집 토픽의 파티션별 끝 오프셋. 모든 페이지의 브로커 ACK를 받은 뒤 AdminClient listOffsets(latest)로 읽어
--   기록하고 round-closed에도 싣는다
-- 판정은 analysis.consumer_offset.next_offset이 모든 파티션에서 end_offset 이상이 된 뒤 시작한다(둘 다 '다음 오프셋' 의미)
-- 회차 입력 건수 = 직전 회차 end_offset부터 이번 end_offset까지의 메시지 수(파티션 합)
-- topic_uuid는 Kafka 토픽 ID다. 브로커를 다시 만들어 ID가 바뀌면 이전 세대 오프셋과 비교하지 않고 그 회차는 SKIPPED
CREATE TABLE collection.round_offset (
  round_at     timestamptz  NOT NULL REFERENCES collection.round_run (round_at),
  topic        varchar(100) NOT NULL,
  partition_no integer      NOT NULL,
  topic_uuid   uuid         NOT NULL,           -- Kafka 토픽 ID (토픽을 다시 만들면 바뀜)
  end_offset   bigint       NOT NULL,           -- 다음에 쓸 오프셋 = 마지막 메시지 오프셋 + 1
  PRIMARY KEY (round_at, topic, partition_no),
  CONSTRAINT ck_round_offset CHECK (partition_no >= 0 AND end_offset >= 0)
);

-- 쿼터 예약: 호출 전에 조건부 UPDATE로 예약하고(한도를 넘으면 0행이라 호출하지 않음), 응답을 받으면 실제 사용량으로 바꾼다
--   UPDATE collection.quota_budget SET reserved = reserved + :cost
--    WHERE platform = :p AND quota_type = :q AND window_start = :w AND used + reserved + :cost <= quota_limit
-- 여러 스케줄러와 재시도가 동시에 호출해도 한도를 넘지 않는다. YouTube는 태평양 시간 하루, Instagram은 1시간, NAVER는 하루 단위
-- 쿼터 종류: GENERAL은 플랫폼 기본 한도(YouTube는 search.list를 뺀 메서드가 함께 쓰는 unit, Instagram·NAVER는 호출 수),
--   SEARCH는 YouTube search.list의 하루 호출 수(따로 셈). 호출 하나는 자기 종류의 예산만 예약한다
-- 응답을 받으면(오류 응답 포함) 예약을 사용량으로 옮기고, 시간 초과로 응답을 못 받은 호출도 사용한 것으로 친다
--   호출 중에 프로세스가 끝나 남은 예약은 돌려받지 않고 그 기간이 끝나면 버린다(한도를 넘지 않는 쪽으로 셈. 호출별 예약 기록은 두지 않음)
--   제공사 한도가 줄어 403 quotaExceeded를 받으면 그 종류의 서킷을 다음 기간까지 연다
CREATE TABLE collection.quota_budget (
  platform     varchar(20) NOT NULL,
  quota_type   varchar(10) NOT NULL DEFAULT 'GENERAL',   -- GENERAL, SEARCH(YouTube search.list)
  window_start timestamptz NOT NULL,
  quota_limit  integer     NOT NULL,
  reserved     integer     NOT NULL DEFAULT 0,   -- 호출 중
  used         integer     NOT NULL DEFAULT 0,   -- 응답을 받았거나 시간 초과로 끝난 호출
  PRIMARY KEY (platform, quota_type, window_start),
  CONSTRAINT ck_quota_amounts CHECK (quota_limit > 0 AND reserved >= 0 AND used >= 0),
  CONSTRAINT ck_quota_platform CHECK (platform IN ('YOUTUBE', 'INSTAGRAM', 'NAVER')),
  CONSTRAINT ck_quota_type CHECK (quota_type = 'GENERAL' OR (quota_type = 'SEARCH' AND platform = 'YOUTUBE'))
);

-- 수집 실행 기록. 회차 작업은 round_run을 참조하고 하루 작업(NAVER 등)은 round_at이 NULL
-- 30일 보관. 지울 때는 collection_run(raw_payload는 CASCADE) → round_offset → round_run 순서
CREATE TABLE collection.collection_run (
  run_id      uuid        PRIMARY KEY DEFAULT uuidv7(),
  round_at    timestamptz REFERENCES collection.round_run (round_at),   -- 하루 작업(NAVER 등)은 NULL
  platform    varchar(20) NOT NULL,              -- YOUTUBE, INSTAGRAM, NAVER
  job         varchar(30) NOT NULL,              -- CHART, VIDEO_STATS, WEBSUB_DETAIL, UPLOAD_RECONCILE,
                                                 -- AVAILABILITY, CHANNEL, IG_RECENT, NAVER_TREND, SEARCH
  quota_day   date        NOT NULL,              -- 제공사 쿼터 일자 (YouTube는 태평양 시간)
  status      varchar(12) NOT NULL,              -- RUNNING, SUCCEEDED, PARTIAL, FAILED
  error_class varchar(20),                       -- AUTH, QUOTA, RATE_LIMIT, SERVER, SCHEMA
  item_count  integer     NOT NULL DEFAULT 0,
  page_count  integer     NOT NULL DEFAULT 0,
  quota_cost  integer     NOT NULL DEFAULT 0,    -- 페이지마다 더한다. SEARCH 작업은 search.list 호출 수, 나머지는 GENERAL 단위
                                                 --   쿼터 일자와 종류별 합계로 예산을 확인한다
  started_at  timestamptz NOT NULL,
  finished_at timestamptz,
  CONSTRAINT ck_run_platform CHECK (platform IN ('YOUTUBE', 'INSTAGRAM', 'NAVER')),
  CONSTRAINT ck_run_job CHECK (job IN ('CHART', 'VIDEO_STATS', 'WEBSUB_DETAIL', 'UPLOAD_RECONCILE',
                                       'AVAILABILITY', 'CHANNEL', 'IG_RECENT', 'NAVER_TREND', 'SEARCH')),
  CONSTRAINT ck_run_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'PARTIAL', 'FAILED')),
  CONSTRAINT ck_run_error CHECK (error_class IN ('AUTH', 'QUOTA', 'RATE_LIMIT', 'SERVER', 'SCHEMA'))
);
CREATE INDEX ix_collection_run_round ON collection.collection_run (round_at, job);
CREATE INDEX ix_collection_run_quota ON collection.collection_run (platform, quota_day);

-- 원본 페이지(S3) 목록. 수집 이벤트는 outbox 없이 페이지의 항목을 Kafka로 바로 보낸다(멱등 프로듀서, acks=all)
-- 상태: PENDING(행 먼저 기록) → STORED(S3 저장 확인) → PUBLISHED(모든 항목의 브로커 ACK)
-- 복구 잡: PENDING인데 S3 객체가 있으면 STORED로, 없으면 그 작업을 다시 수집 / STORED는 다시 발행
--   브로커 데이터가 날아가면 기간을 정해 PUBLISHED 페이지까지 다시 발행한다. 소비자는 멱등이라 중복은 무해
CREATE TABLE collection.raw_payload (
  payload_id   uuid        PRIMARY KEY DEFAULT uuidv7(),
  run_id       uuid        NOT NULL REFERENCES collection.collection_run (run_id) ON DELETE CASCADE,
  page_no      integer     NOT NULL,
  object_key   text        NOT NULL,             -- raw/{platform}/{yyyy}/{MM}/{dd}/{runId}-{page}.json.gz
  sha256       char(64)    NOT NULL,
  item_count   integer     NOT NULL,
  status       varchar(10) NOT NULL DEFAULT 'PENDING',
  collected_at timestamptz NOT NULL,             -- 응답을 받은 시각. 항목 이벤트의 collectedAt
  published_at timestamptz,                      -- 페이지의 항목 이벤트가 모두 ACK를 받은 시각
  expires_at   timestamptz NOT NULL,             -- 30일 (재발행, 정제 재처리. YouTube API 데이터 보관 기한)
  UNIQUE (run_id, page_no),
  CONSTRAINT ck_raw_status CHECK (status IN ('PENDING', 'STORED', 'PUBLISHED')),
  CONSTRAINT ck_raw_published CHECK ((status = 'PUBLISHED') = (published_at IS NOT NULL))
);
CREATE INDEX ix_raw_payload_expires ON collection.raw_payload (expires_at);
CREATE INDEX ix_raw_payload_open ON collection.raw_payload (collected_at) WHERE status <> 'PUBLISHED';

-- 추적 채널(최근 7일 인기 차트 진입 순, 카테고리별 상한)과 WebSub 구독 상태
-- 추적 채널이 7일 사이 10% 넘게 바뀌면 판정은 추적 채널에서 온 근거 중 두 구간 내내 추적한 채널(selected_at이 이전 구간 시작보다
--   이르고, dropped_at이 없거나 회차 뒤인 채널) 것만 세서 G를 계산한다(판정 알고리즘 탭 9). lufilt-worker는 tracked_channel_v1로 읽는다
CREATE TABLE collection.tracked_channel (
  channel_id         varchar(100) PRIMARY KEY,
  category_id        varchar(8),
  chart_hits_7d      integer     NOT NULL DEFAULT 0,
  status             varchar(10) NOT NULL DEFAULT 'ACTIVE',   -- ACTIVE, DROPPED
  sub_status         varchar(10) NOT NULL DEFAULT 'PENDING',  -- PENDING, ACTIVE, EXPIRED, FAILED
  lease_expires_at   timestamptz,                             -- 만료 전에 다시 구독
  last_notified_at   timestamptz,
  last_reconciled_at timestamptz,                             -- 하루 1회 업로드 목록 보충
  selected_at        timestamptz NOT NULL DEFAULT now(),      -- 추적을 시작한 시각. 다시 선정하면 새 시각
  dropped_at         timestamptz,                             -- 추적을 멈춘 시각. DROPPED일 때만 있고 다시 선정하면 NULL
  CONSTRAINT ck_tracked_status CHECK (status IN ('ACTIVE', 'DROPPED')),
  CONSTRAINT ck_tracked_sub CHECK (sub_status IN ('PENDING', 'ACTIVE', 'EXPIRED', 'FAILED')),
  CONSTRAINT ck_tracked_dropped CHECK ((status = 'DROPPED') = (dropped_at IS NOT NULL))
);
CREATE INDEX ix_tracked_lease ON collection.tracked_channel (lease_expires_at) WHERE status = 'ACTIVE';

-- WebSub 알림 수신함: 받으면 바로 저장하고, 회차마다 50개씩 묶어 상세를 조회한다. 알림 시각이 30일 지난 행은 지운다
CREATE TABLE collection.websub_inbox (
  video_id    varchar(32) PRIMARY KEY,
  channel_id  varchar(100) NOT NULL,            -- 구독을 끊은 뒤에도 허브 알림이 올 수 있어 tracked_channel FK 없음(상세 조회 때 걸러냄)
  notified_at timestamptz NOT NULL,              -- 제목·설명 변경 알림이면 갱신하고 fetched_at을 비움
  fetched_at  timestamptz,                       -- NULL이면 상세 조회 대기
  attempts    smallint    NOT NULL DEFAULT 0
);
CREATE INDEX ix_websub_pending ON collection.websub_inbox (notified_at) WHERE fetched_at IS NULL;

-- Instagram 해시태그 7일 한도(계정당 고유 30개)를 처음 조회한 시각으로 센다.
-- 7일 안에 다시 조회해도 타이머는 그대로이고, 7일이 지난 뒤 조회하면 새 자리를 쓴다.
-- 하루 1회 recently_searched_hashtags와 대조해 Meta 쪽에만 있는 해시태그는 지금부터 7일로 본다.
-- 자리를 새로 여는 갱신은 Instagram 수집 작업(ShedLock으로 한 번에 하나)만 한다.
-- 판정은 그 주제의 해시태그(topic_id)를 추적 중일 때만 Instagram을 점수에 넣는다(판정 알고리즘 탭 5). lufilt-worker는 ig_hashtag_v1로 읽는다
CREATE TABLE collection.ig_hashtag (
  hashtag           varchar(100) PRIMARY KEY,    -- # 없이 소문자
  hashtag_id        varchar(40),                 -- ig_hashtag_search 결과
  kind              varchar(8)   NOT NULL,       -- FIXED(20), EXPLORE(6), SPARE(4)
  active            boolean      NOT NULL DEFAULT true,
  topic_id          uuid,                        -- EXPLORE 태그가 추적하는 주제. lufilt-worker 소유라 FK 없음(병합된 주제면 판정이 merged_into를 따라감)
  window_started_at timestamptz,                 -- NULL이면 아직 자리를 쓰지 않음
  last_queried_at   timestamptz,
  CONSTRAINT ck_ig_hashtag_kind CHECK (kind IN ('FIXED', 'EXPLORE', 'SPARE')),
  CONSTRAINT ck_ig_hashtag_text CHECK (hashtag = lower(hashtag) AND hashtag NOT LIKE '#%')   -- # 없이 소문자(앱이 넣기 전에 정규화)
);

-- =====================================================================
-- discovery (lufilt-worker): 수집 항목·주제·별칭·사전·근거
-- =====================================================================
-- 재시도 토픽, S3 재발행, 다른 토픽 사이에서는 순서가 보장되지 않으므로 수집 시각(last_seen_at)을 버전으로 비교한다.
-- 더 늦게 수집한 이벤트면 내용이 같아도 UPDATE해 버전을 올린다. 그래야 늦게 도착한 이전 이벤트가 최신 값을 덮지 못한다
--   예: 14:00 A 반영 → 14:30 A(같은 값)로 버전만 14:30 → 늦게 온 14:15 B는 버전보다 이르므로 버림
--   수집 시각이 같으면 먼저 반영한 값을 둔다(같은 응답이 다시 온 경우)
--   INSERT ... ON CONFLICT (platform, external_id) DO UPDATE SET ...
--    WHERE EXCLUDED.last_seen_at > source_item.last_seen_at
--   RETURNING old.content_hash, old.ad_label(PostgreSQL 18)로 다음 처리를 정한다. 0행이면 더 이른 이벤트라 버린다
--     새 항목이거나 본문(제목·설명·해시태그)이 바뀜: 다시 정제해 새로 맞은 근거만 더한다(있던 근거는 지우지 않음)
--     광고 표시만 바뀜: 근거와 후보 근거의 ad_label만 고친다
--     둘 다 같음: 버전, 채널 이름, 좋아요·댓글 수만 바뀌고 다시 정제하지 않는다
-- 갱신되는 컬럼(last_seen_at, last_checked_at, miss_count, availability, 채널 이름, 좋아요·댓글 수)에는 인덱스가 없어 HOT 갱신이 된다
-- 보관: published_at과 last_seen_at이 모두 30일 지난 행을 하루 1회 ix_item_published로 찾아 지운다(근거는 CASCADE)
CREATE TABLE discovery.source_item (
  platform        varchar(20)  NOT NULL,         -- YOUTUBE, INSTAGRAM
  external_id     varchar(100) NOT NULL,
  channel_id      varchar(100),                  -- Instagram은 NULL (작성자 정보 없음)
  category_id     varchar(8),                    -- YouTube 영상 카테고리, Instagram은 NULL
  url             text         NOT NULL,
  title           text,                          -- 화면 표시용, 보관 기한 적용
  channel_title   varchar(200),                  -- YouTube 채널 이름(snippet.channelTitle). Instagram은 NULL. 화면 표시용, 보관 기한 적용
  media_type      varchar(16),                   -- Instagram 게시물 종류(IMAGE, VIDEO, CAROUSEL_ALBUM). YouTube는 NULL
  like_count      bigint,                        -- Instagram 게시물 카드용. 숨김이면 NULL (0으로 채우지 않음)
  comment_count   bigint,
  content_hash    bigint       NOT NULL,         -- 제목·설명·해시태그를 정규화한 문자열의 64비트 해시 (바뀌면 다시 정제)
  published_at    timestamptz  NOT NULL,
  ad_label        char(1)      NOT NULL,         -- A 광고 표시 검출, N 광고 표시 미검출, U 확인 불가(N으로 세지 않음). 플랫폼별 규칙은 판정 알고리즘 탭
  is_backfill     boolean      NOT NULL DEFAULT false,
  availability    varchar(16)  NOT NULL DEFAULT 'AVAILABLE',  -- AVAILABLE, UNAVAILABLE, NOT_EMBEDDABLE
  first_seen_at   timestamptz  NOT NULL,         -- LUFILT가 처음 수집한 시각
  last_seen_at    timestamptz  NOT NULL,         -- 마지막으로 반영한 collectedAt(버전). 더 늦게 수집한 이벤트마다 올림
  last_checked_at timestamptz,
  miss_count      smallint     NOT NULL DEFAULT 0,
  PRIMARY KEY (platform, external_id),
  CONSTRAINT ck_item_platform CHECK (platform IN ('YOUTUBE', 'INSTAGRAM')),
  CONSTRAINT ck_item_ad_label CHECK (ad_label IN ('A', 'N', 'U')),
  CONSTRAINT ck_item_availability CHECK (availability IN ('AVAILABLE', 'UNAVAILABLE', 'NOT_EMBEDDABLE')),
  CONSTRAINT ck_item_media CHECK (media_type IS NULL OR (platform = 'INSTAGRAM' AND media_type IN ('IMAGE', 'VIDEO', 'CAROUSEL_ALBUM'))),
  CONSTRAINT ck_item_counts CHECK ((like_count IS NULL OR like_count >= 0) AND (comment_count IS NULL OR comment_count >= 0))
) WITH (fillfactor = 90);
CREATE INDEX ix_item_published ON discovery.source_item (platform, published_at DESC);

-- 주제와 별칭은 지우지 않는다(병합·차단은 상태로 표시). 그래서 이를 참조하는 컬럼(evidence.alias_id 등)에는 FK 확인용 인덱스를 따로 두지 않는다
-- 정규화 키로 주제를 찾는 곳은 topic_alias 하나다. 주제를 만들 때 대표 키도 별칭(RULE)으로 함께 넣는다
--   topic.normalized_key는 주제 생성의 멱등 확인에만 쓴다. 병합하면 별칭은 대상 주제로 옮겨지지만 이 키는 원래 주제(MERGED)에 남는다
CREATE TABLE discovery.topic (
  topic_id           uuid   PRIMARY KEY DEFAULT uuidv7(),
  canonical_name     varchar(100) NOT NULL,
  normalized_key     varchar(100) NOT NULL UNIQUE,   -- 생성 멱등 확인용. 키로 주제를 찾을 때는 topic_alias를 본다
  entity_type        varchar(20)  NOT NULL,      -- BRAND, PRODUCT, INGREDIENT, PERSON, WORK, PLACE, ACTIVITY, CONCEPT
  description        varchar(200),               -- 운영자가 검수 화면에서 쓰는 한 줄 설명(EDIT_TOPIC 명령). 없으면 화면에서 뺀다
  category_id        varchar(8)   NOT NULL DEFAULT 'OTHER',   -- 근거 YouTube 카테고리 최빈값, 없으면 OTHER
  status             varchar(10)  NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE, MERGED, BLOCKED(410)
  merged_into        uuid   REFERENCES discovery.topic (topic_id),   -- 병합된 주제는 301로 안내
                                                 -- 병합: 별칭·근거는 대상 주제로 옮기고(근거 중복은 하나만), 전망·판정 이력은
                                                 -- 원래 ID로 남긴다. topic-merged 이벤트로 lufilt-api가 관심 목록을 옮긴다
  first_seen_at      timestamptz,                -- 추적 표본에서 가장 이른 게시 시각
  first_detected_at  timestamptz,                -- 신규 후보 조건을 처음 통과한 회차
  first_published_at timestamptz,                -- 처음 공개된 회차
  created_at         timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT ck_topic_merge CHECK ((status = 'MERGED') = (merged_into IS NOT NULL)),
  CONSTRAINT ck_topic_self_merge CHECK (merged_into <> topic_id),
  CONSTRAINT ck_topic_status CHECK (status IN ('ACTIVE', 'MERGED', 'BLOCKED')),
  CONSTRAINT ck_topic_entity CHECK (entity_type IN ('BRAND', 'PRODUCT', 'INGREDIENT', 'PERSON',
                                                    'WORK', 'PLACE', 'ACTIVITY', 'CONCEPT'))
);

CREATE TABLE discovery.topic_alias (
  alias_id       uuid   PRIMARY KEY DEFAULT uuidv7(),
  topic_id       uuid         NOT NULL REFERENCES discovery.topic (topic_id),
  alias_text     varchar(100) NOT NULL,
  normalized_key varchar(100) NOT NULL UNIQUE,   -- 공백·기호 제거, 영문 소문자. 키 → 주제 조회의 유일한 기준
  source         varchar(10)  NOT NULL,          -- RULE, DICT, MANUAL
  created_at     timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT uq_alias_topic UNIQUE (alias_id, topic_id),   -- 근거의 (별칭, 주제) 복합 FK용
  CONSTRAINT ck_alias_source CHECK (source IN ('RULE', 'DICT', 'MANUAL'))
);
CREATE INDEX ix_alias_topic ON discovery.topic_alias (topic_id);
-- 유사 검색은 DB가 아니라 워커 메모리의 글자 2-gram 색인으로 한다 (DB 로케일·확장에 기대지 않음, 사전 version이 바뀌면 다시 읽음)

-- 별칭 검수 큐: 정확히 맞는 별칭이 없고 유사도가 기준 이상인 후보
CREATE TABLE discovery.alias_candidate (
  candidate_id       uuid   PRIMARY KEY DEFAULT uuidv7(),
  normalized_key     varchar(100) NOT NULL UNIQUE,
  alias_text         varchar(100) NOT NULL,
  suggested_topic_id uuid   REFERENCES discovery.topic (topic_id),
  similarity         real,                       -- 글자 2-gram 유사도 (워커가 계산)
  seen_count         integer      NOT NULL DEFAULT 1,
  status             varchar(10)  NOT NULL DEFAULT 'PENDING',  -- PENDING, APPROVED, REJECTED
  created_at         timestamptz  NOT NULL DEFAULT now(),
  reviewed_at        timestamptz,
  CONSTRAINT ck_candidate_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);
CREATE INDEX ix_candidate_pending ON discovery.alias_candidate (seen_count DESC) WHERE status = 'PENDING';

-- Nori 사용자 사전·불용어·광고 표기·유통 행사 태그. 정제만 읽고 판정은 읽지 않는다
-- 행을 고치거나 지우지 않고 바꿀 때마다 새 행을 추가한다(추가는 active true, 끄기는 active false)
--   version은 사전 전체 버전이다. EDIT_DICTIONARY 명령을 적용하는 트랜잭션에서 pg_advisory_xact_lock(hashtext('lufilt.dict'))을
--   잡고 지금 최대값 + 1로 정한다. 소비자는 최대 version이 바뀌면 다음 묶음부터 다시 읽는다
-- 버전 V의 사전 = version ≤ V인 행 중 (kind, term)마다 version이 가장 큰 행이 active인 것. 현재 사전도 같은 방법으로 읽는다
--   그래서 round_result.input_versions의 dict 버전으로 그 회차 근거를 만든 사전을 그대로 되살릴 수 있다
CREATE TABLE discovery.dict_entry (
  entry_id   uuid   PRIMARY KEY DEFAULT uuidv7(),
  kind       varchar(12)  NOT NULL,              -- USER_NOUN, STOPWORD, AD_TAG, EVENT_TAG
  term       varchar(100) NOT NULL,
  version    integer      NOT NULL,              -- 이 행을 추가한 사전 버전
  active     boolean      NOT NULL DEFAULT true, -- false = 이 버전부터 끔
  created_by uuid,
  created_at timestamptz  NOT NULL DEFAULT now(),
  UNIQUE (kind, term, version),
  CONSTRAINT ck_dict_kind CHECK (kind IN ('USER_NOUN', 'STOPWORD', 'AD_TAG', 'EVENT_TAG')),
  CONSTRAINT ck_dict_version CHECK (version > 0)
);

-- 주제-콘텐츠 근거. 구간 집계에 쓰는 값은 source_item에서 복사해 둔다
CREATE TABLE discovery.evidence (
  topic_id     uuid         NOT NULL REFERENCES discovery.topic (topic_id),
  platform     varchar(20)  NOT NULL,
  external_id  varchar(100) NOT NULL,
  alias_id     uuid,                             -- 같은 주제의 별칭만(fk_evidence_alias)
  match_field  varchar(10)  NOT NULL,            -- TITLE, DESC, HASHTAG, CAPTION
  channel_id   varchar(100),
  published_at timestamptz  NOT NULL,
  ad_label     char(1)      NOT NULL,            -- source_item에서 복사. 광고 표시가 바뀌면 함께 고친다
  is_backfill  boolean      NOT NULL DEFAULT false,   -- 백필분은 구간 집계에서 뺀다
  collected_at timestamptz  NOT NULL,            -- 근거를 만든 이벤트의 collectedAt. 회차 R은 collected_at < cutoff_at(R)만 센다
  PRIMARY KEY (topic_id, platform, external_id),
  FOREIGN KEY (platform, external_id)
    REFERENCES discovery.source_item (platform, external_id) ON DELETE CASCADE,
  -- 별칭은 같은 주제의 것만 가리킨다. 병합은 별칭과 근거를 한 트랜잭션에서 대상 주제로 옮기므로(두 표를 차례로 바꾸는 사이에는
  --   잠깐 어긋남) 커밋할 때 확인한다. alias_id가 NULL이면 확인하지 않는다(MATCH SIMPLE)
  CONSTRAINT fk_evidence_alias FOREIGN KEY (alias_id, topic_id)
    REFERENCES discovery.topic_alias (alias_id, topic_id) DEFERRABLE INITIALLY DEFERRED,
  CONSTRAINT ck_evidence_ad_label CHECK (ad_label IN ('A', 'N', 'U')),
  CONSTRAINT ck_evidence_field CHECK (match_field IN ('TITLE', 'DESC', 'HASHTAG', 'CAPTION'))
) WITH (autovacuum_vacuum_insert_scale_factor = 0.05);  -- 추가 위주라 visibility map을 자주 갱신해야 Index Only Scan이 힙을 덜 읽음
-- 회차마다 24시간·7일 구간을 다시 세는 집계가 인덱스 위주로 읽도록 집계 컬럼을 INCLUDE
--   구간: published_at ∈ (round_at − 기간, round_at] AND collected_at < cutoff_at
CREATE INDEX ix_evidence_window ON discovery.evidence (published_at)
  INCLUDE (topic_id, platform, ad_label, channel_id, collected_at) WHERE NOT is_backfill;
CREATE INDEX ix_evidence_topic ON discovery.evidence (topic_id, published_at DESC);
CREATE INDEX ix_evidence_item ON discovery.evidence (platform, external_id);

-- 신규 주제 후보의 근거: 기존 주제·별칭에 맞지 않은 명사구를 정규화 키로 저장한다(워커 메모리에만 두지 않음)
-- 후보 조건(24시간 안 YouTube 콘텐츠 3개, 독립 채널 2개)은 이 표를 키로 세므로 재시작이나 파티션 분배와 관계없이 같다
-- 조건을 넘으면 한 트랜잭션에서 pg_advisory_xact_lock(hashtext(키)) → 주제·별칭 생성(ON CONFLICT DO NOTHING)
--   → 이 키의 행을 evidence로 옮기고 삭제한다. 승격 뒤 늦게 들어온 같은 키의 행은 1분 주기 정리 잡이 evidence로 옮긴다
-- 48시간 지난 행은 지운다(후보 창 24시간 + 여유)
CREATE TABLE discovery.candidate_evidence (
  normalized_key varchar(100) NOT NULL,
  platform       varchar(20)  NOT NULL,
  external_id    varchar(100) NOT NULL,
  phrase_text    varchar(100) NOT NULL,          -- 처음 본 표기 (주제 이름 후보)
  match_field    varchar(10)  NOT NULL,
  channel_id     varchar(100),
  published_at   timestamptz  NOT NULL,
  ad_label       char(1)      NOT NULL,
  is_backfill    boolean      NOT NULL DEFAULT false,
  collected_at   timestamptz  NOT NULL,
  PRIMARY KEY (normalized_key, platform, external_id),
  FOREIGN KEY (platform, external_id)
    REFERENCES discovery.source_item (platform, external_id) ON DELETE CASCADE,
  CONSTRAINT ck_cand_ad_label CHECK (ad_label IN ('A', 'N', 'U')),
  CONSTRAINT ck_cand_field CHECK (match_field IN ('TITLE', 'DESC', 'HASHTAG', 'CAPTION'))
);
CREATE INDEX ix_cand_evidence_item ON discovery.candidate_evidence (platform, external_id);   -- FK, 광고 표시 갱신
CREATE INDEX ix_cand_evidence_collected ON discovery.candidate_evidence (collected_at);      -- 48시간 정리

-- =====================================================================
-- signal (lufilt-worker): 회차 영상 통계·수집량·검색 지수
-- =====================================================================
-- 인기 차트(15분)·영상 통계(30분) 표본 이력. 급상승 계산(최근 3시간)에만 쓰므로 일 파티션 2일만 두고 DROP.
-- 임시 테이블에 COPY한 뒤 INSERT ... ON CONFLICT DO NOTHING으로 넣는다
-- 같은 표본이 다시 와도(재시도, S3 재발행) 키가 같아 한 번만 저장된다(ON CONFLICT DO NOTHING)
-- 보관 기간보다 오래된 표본은 저장하지 않고 건너뛴다(지운 파티션에 넣으려다 실패하지 않게)
-- source_item FK 없음: 통계와 항목이 서로 다른 Kafka 토픽으로 와서 순서가 바뀔 수 있다. 판정에서 source_item과 조인해 없는 통계는 뺀다
CREATE TABLE signal.video_stat (
  sampled_at    timestamptz  NOT NULL,           -- 수집기가 응답을 받은 시각(collectedAt)
  platform      varchar(20)  NOT NULL,
  external_id   varchar(100) NOT NULL,
  category_id   varchar(8),
  chart_rank    smallint,                        -- 영상 통계로만 받으면 NULL
  view_count    bigint,
  like_count    bigint,                          -- 숨김이면 NULL (0으로 채우지 않음)
  comment_count bigint,
  PRIMARY KEY (sampled_at, platform, external_id),
  CONSTRAINT ck_stat_platform CHECK (platform IN ('YOUTUBE', 'INSTAGRAM'))
) PARTITION BY RANGE (sampled_at);

-- 플랫폼별 시간당 수집량: 커버리지(이번 시간 수집량 ÷ 최근 7일 같은 시간대 중앙값)가 0.7 아래면 그 플랫폼 상태 변화를 보류한다. 30일 보관
CREATE TABLE signal.platform_volume (
  platform    varchar(20) NOT NULL,
  bucket_hour timestamptz NOT NULL,
  collected_n integer     NOT NULL,
  non_ad_n    integer     NOT NULL,
  PRIMARY KEY (platform, bucket_hour),
  CONSTRAINT ck_volume_platform CHECK (platform IN ('YOUTUBE', 'INSTAGRAM'))
);

-- NAVER 검색어 트렌드: 하루 1회 최근 30일을 받는다. 같은 요청(request_id) 안의 상대값끼리만 비교하고 화면은 가장 최근 요청 값만 쓴다
--   받은 뒤 21일 보관(expires_at = fetched_at + 21일)
CREATE TABLE signal.search_index (
  topic_id    uuid         NOT NULL REFERENCES discovery.topic (topic_id),
  bucket_date date         NOT NULL,
  request_id  uuid         NOT NULL,
  ratio       numeric(9,5),                      -- NULL = 누락 (0과 구분)
  fetched_at  timestamptz  NOT NULL,
  expires_at  timestamptz  NOT NULL,
  PRIMARY KEY (topic_id, bucket_date, request_id)
);
CREATE INDEX ix_search_index_expires ON signal.search_index (expires_at);

-- =====================================================================
-- analysis (lufilt-worker): 회차 판정·급상승·전망·평가
-- =====================================================================
-- 회차 판정 기록. InputValidationStep이 입력(next_offset ≥ end_offset, 토픽 ID 일치)을 확인한 뒤 RUNNING으로 시작한다
-- 실패율 = failed_events ÷ input_events. 1%를 넘거나 커버리지가 부족하면 상태 변화를 보류한다(점수는 계산)
-- 같은 회차는 같은 JobInstance다(식별 파라미터는 roundAt 하나). 재시작하면 input_versions의 버전으로 다시 계산한다
-- 30일 보관(이전 구간 회차의 커버리지 확인, 운영 기록)
CREATE TABLE analysis.round_result (
  round_at         timestamptz PRIMARY KEY,
  status           varchar(10) NOT NULL,         -- RUNNING, SUCCEEDED, SKIPPED, FAILED
  input_events     integer,                      -- 회차 입력 건수 (round_offset 참고)
  failed_events    integer,                      -- 입력 오프셋 범위에서 재시도 대기(RETRYING)와 최종 실패(DEAD)인 건수
  consumer_lag     bigint,                       -- 마감 때 정제 소비 지연(건)
  input_versions   jsonb,                        -- 고정한 입력 버전 {"rule":"rules-v1","dict":42,"merge":"<마지막 병합 명령 ID>"}
  coverage         jsonb,                        -- 플랫폼별 커버리지와 비교 가능 여부 {"YOUTUBE":{"ratio":0.98,"comparable":true}}
  transitions_held boolean     NOT NULL DEFAULT false,  -- 상태 변화 보류 회차 (연속 횟수를 세지도 끊지도 않음)
  topic_count      integer,
  surge_count      integer,
  started_at       timestamptz NOT NULL DEFAULT now(),
  finished_at      timestamptz,
  detail           jsonb,                        -- SKIPPED·FAILED 사유
  CONSTRAINT ck_result_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'SKIPPED', 'FAILED')),
  CONSTRAINT ck_result_events CHECK (failed_events IS NULL OR (failed_events >= 0 AND input_events IS NOT NULL))
);

-- 수집 토픽의 소비 위치: 정제한 업무 데이터, 실패 건(failed_event)과 같은 트랜잭션에 '다음에 읽을 오프셋'을 기록한다
--   (Kafka consumer position과 같은 의미). 재시작하면 Kafka 커밋 대신 이 값으로 seek한다
-- 저장된 topic_uuid가 지금 토픽 ID와 다르면 seek하지 않고 경보를 낸다. 브로커를 새로 만들면(데이터 유실)
--   이 행과 failed_event를 지우고 S3 원본에서 다시 발행한다
CREATE TABLE analysis.consumer_offset (
  consumer_group varchar(60)  NOT NULL,
  topic          varchar(100) NOT NULL,
  partition_no   integer      NOT NULL,
  topic_uuid     uuid         NOT NULL,          -- 이 오프셋을 읽은 토픽 세대
  next_offset    bigint       NOT NULL,          -- 다음에 읽을 오프셋 = 마지막으로 처리한 오프셋 + 1
  updated_at     timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (consumer_group, topic, partition_no),
  CONSTRAINT ck_consumer_offset CHECK (partition_no >= 0 AND next_offset >= 0)
) WITH (fillfactor = 70);                        -- 묶음마다 갱신되는 작은 표라 HOT 갱신 공간을 넉넉히 둔다

-- 정제에 실패한 수집 이벤트. 묶음 소비 트랜잭션에서 업무 데이터, consumer_offset과 함께 기록하므로 실패 건을 잃지 않는다
-- 재처리 잡(30초마다)이 next_attempt_at이 지난 RETRYING을 FOR UPDATE SKIP LOCKED로 꺼내 다시 정제한다(1분, 10분 뒤)
--   성공하면 지우고, 세 번째 실패면 DEAD. 순서 역전은 source_item의 수집 시각 비교로 막는다
-- DEAD는 운영자 재처리(REPLAY_DLQ, attempts를 1로 되돌림)를 기다리고 7일 뒤 지운다
-- 회차 실패율은 입력 오프셋 범위(직전 회차 end_offset ≤ kafka_offset < 이번 end_offset)에서 그 회차 토픽 ID(round_offset.topic_uuid)와
--   같은 행 수로 센다
-- 키에 토픽 세대(topic_uuid)를 넣는다. 브로커를 다시 만들면 오프셋을 0부터 다시 쓰는데, 복구 절차가 이전 행을 지우지 못해도 부딪히지 않는다
CREATE TABLE analysis.failed_event (
  topic           varchar(100) NOT NULL,
  partition_no    integer      NOT NULL,
  kafka_offset    bigint       NOT NULL,
  topic_uuid      uuid         NOT NULL,
  event_key       varchar(130),                  -- 메시지 키 platform:externalId
  payload         bytea        COMPRESSION lz4 NOT NULL,   -- 메시지 원문 (역직렬화에 실패한 건도 저장)
  collected_at    timestamptz,                   -- 역직렬화에 실패하면 NULL
  status          varchar(8)   NOT NULL DEFAULT 'RETRYING',  -- RETRYING, DEAD
  attempts        smallint     NOT NULL DEFAULT 1,
  next_attempt_at timestamptz,                   -- RETRYING일 때만
  last_error      varchar(300),
  failed_at       timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (topic, partition_no, topic_uuid, kafka_offset),
  CONSTRAINT ck_failed_status CHECK (status IN ('RETRYING', 'DEAD')),
  CONSTRAINT ck_failed_next CHECK ((status = 'RETRYING') = (next_attempt_at IS NOT NULL)),
  CONSTRAINT ck_failed_attempts CHECK (attempts >= 1)
);
CREATE INDEX ix_failed_due ON analysis.failed_event (next_attempt_at) WHERE status = 'RETRYING';
CREATE INDEX ix_failed_dead ON analysis.failed_event (failed_at) WHERE status = 'DEAD';   -- 운영 화면, 7일 보관

-- 회차 입력 지표: MetricAggregationStep이 한 트랜잭션(REPEATABLE READ라 문장이 여러 개여도 한 스냅샷)에서 INSERT ... SELECT로
--   모든 주제를 한 번에 계산해 이 표와 round_topic_input을 함께 고정한다
-- 뒤의 Step은 이 두 표만 읽으므로 재시작하거나 판정 중 병합·재처리가 일어나도 같은 입력으로 판정한다. 일 파티션, 2일 보관
-- 이전 구간 값은 R − P 회차가 그때 보던 근거로 다시 센다(정각으로 내리지 않음)
--   현재: published_at ∈ (R − 기간, R]        AND collected_at < cutoff_at(R)
--   이전: published_at ∈ (R − P − 기간, R − P] AND collected_at < cutoff_at(R − P)   (P = 24시간, 7일)
-- 근거는 30일 보관이라 지난 회차도 다시 계산할 수 있다(5주차 백필). 단 병합·광고 표시 변경 이후 값이 된다
-- 현재·이전 값이 모두 0인 주제는 행을 쓰지 않는다(없으면 0)
-- 일 파티션 테이블(video_stat, round_metric, round_topic_input, assessment)에는 FK를 걸지 않는다. FK가 있으면 새 파티션을 만들 때 부모 테이블을
--   잠근 채 discovery.topic 쓰기가 끝나기를 기다리고, 그동안 이 테이블을 읽고 쓰는 쿼리가 모두 막힌다
--   topic_id는 FK가 걸린 근거(evidence)에서만 집계하므로 없는 주제가 들어오지 않는다
-- round_at은 회차 시각 값으로만 참조한다. 백필 Job이 판정 기록 없이 지난 회차 입력을 다시 만들고, 공개는 SUCCEEDED 회차만 한다
CREATE TABLE analysis.round_metric (
  round_at    timestamptz NOT NULL,
  topic_id    uuid        NOT NULL,              -- FK 없음(일 파티션, 위 설명)
  platform    varchar(20) NOT NULL,
  n_1d        integer     NOT NULL,              -- 광고 표시 미검출(N)
  a_1d        integer     NOT NULL,              -- 광고 표시 검출(A)
  u_1d        integer     NOT NULL,              -- 확인 불가(U)
  n_1d_prev   integer,                           -- R − 24시간 회차의 1일 구간 N. 그 회차가 수집 시작 전이거나 커버리지 부족이면 NULL
  n_7d        integer     NOT NULL,
  a_7d        integer     NOT NULL,
  u_7d        integer     NOT NULL,
  n_7d_prev   integer,                           -- R − 7일 회차의 7일 구간 N. NULL 조건은 n_1d_prev와 같음
  channels_7d integer,                           -- 독립 채널 수, Instagram은 NULL
  PRIMARY KEY (round_at, topic_id, platform),
  CONSTRAINT ck_rmetric_platform CHECK (platform IN ('YOUTUBE', 'INSTAGRAM'))
) PARTITION BY RANGE (round_at);

-- 회차 주제 입력: round_metric과 같은 트랜잭션에서 판정할 주제마다 1행을 고정한다
--   판정할 주제 = 이번 회차 round_metric 행이 있거나, 급상승 값이 있거나, 직전 판정 회차에 assessment 행이 있는 주제
-- 영상 통계, 근거, 주제, 전망, 이전 회차 결과에서 읽어야 하는 값을 여기에 모은다. AssessmentStep은 round_metric과 이 표만 읽으므로
--   판정 중 늦은 표본, 병합, 광고 표시 변경, 앞 회차 완료가 있어도 재시작 결과가 같다. 일 파티션, 2일 보관
-- 카드는 판정으로 바뀌는 값이 아니라서 여기에만 둔다(assessment에 다시 쓰지 않음). 목록 뷰(round_topic_v1)가 합쳐 읽는다
CREATE TABLE analysis.round_topic_input (
  round_at    timestamptz NOT NULL,
  topic_id    uuid        NOT NULL,              -- FK 없음(일 파티션, round_metric 설명)
  surge_score numeric(14,2),                     -- 유효 영상의 시간당 조회수 증가 합. 유효 영상이 없으면 NULL. 회차 상위 10%(p90)도 이 값으로 셈
  inputs      jsonb       NOT NULL,              -- 판정 입력: 카테고리, 첫 관측·첫 공개 시각, 처음 24시간 광고 비율, 유효 영상 수,
                                                 --   직전 12회차 급상승 값 평균과 기록 회차 수, 직전 판정 회차의 상태·대기 상태·연속 횟수,
                                                 --   24시간 전 회차 점수와 참여 플랫폼, 고정할 때 발표돼 있던 전망 점수
  card        jsonb       COMPRESSION lz4 NOT NULL,   -- 이름, 7일 일별 추이, 대표 영상(광고 표시 제외)
  PRIMARY KEY (round_at, topic_id)
) PARTITION BY RANGE (round_at);

-- 회차 판정 결과이자 트렌드 목록 읽기 모델. 일 파티션, 2일 보관 (00:00 회차는 assessment_daily로 복사)
-- AssessmentStep이 round_metric과 round_topic_input만 읽어 계산한다. 카드는 round_topic_input에 있다
-- lufilt-api는 반영된 회차를 Pod마다 한 번 읽어 메모리에서 정렬·필터·급상승 순위를 처리하므로 기본 키 외 인덱스가 없다
-- 7일 구간에 근거가 없고 상태도 그대로인 휴면 주제는 행을 쓰지 않는다 (행이 없으면 휴면으로 응답)
CREATE TABLE analysis.assessment (
  round_at        timestamptz  NOT NULL,
  topic_id        uuid         NOT NULL,         -- FK 없음(일 파티션, round_metric 설명)
  category_id     varchar(8)   NOT NULL,         -- 근거 YouTube 카테고리 최빈값, 없으면 OTHER
  state           varchar(12)  NOT NULL,         -- EMERGING, RISING, PEAK, DECLINING, DORMANT, CANDIDATE, INSUFFICIENT
  score           numeric(5,2),                  -- 트렌드 점수(0~100, 판정 알고리즘 탭 5), 조건 미달이면 NULL
  score_delta     numeric(5,2),                  -- 24시간 전 회차 대비(점). 그 회차 기록이 없거나 score_platforms가 다르면 NULL
  score_platforms varchar(20)[] NOT NULL DEFAULT '{}',   -- 점수에 반영한 플랫폼
  forecast_score  numeric(5,2),                  -- 오늘 발표한 7일 전망 점수(화면의 '상승 점수'), 목록 기본 정렬
  nature          varchar(20),                   -- ORGANIC, AD_IGNITED, AD_DRIVEN, FLASH, NULL = 판단 보류 (API trendType)
  ad_ratio        numeric(5,4),                  -- A ÷ (A + N). U(확인 불가)는 분모에서 뺀다. 분모 0이면 NULL
  unknown_ratio   numeric(5,4),                  -- U ÷ (A + N + U). API unknownRatio
  n_1d            integer,                       -- n_* 는 광고 표시 미검출(N) 건수 (round_metric 복사)
  n_1d_prev       integer,
  n_7d            integer,
  n_7d_prev       integer,
  channels_7d     integer,
  is_new          boolean      NOT NULL DEFAULT false,
  first_seen_at   timestamptz,
  surge_score     numeric(14,2),                 -- 인기 차트 영상의 시간당 조회수 증가량 합
  surge_ratio     numeric(8,2),                  -- 직전 3시간(이번 회차 제외) 평균 대비 배수. 평균이 0이거나 기록이 4회차 미만이면 NULL
  is_surge        boolean      NOT NULL DEFAULT false,
  platform_states jsonb        NOT NULL,         -- {"YOUTUBE":"RISING","INSTAGRAM":"CANDIDATE"}
  reasons         jsonb        NOT NULL,         -- 판정 이유, 대기 중인 상태와 연속 횟수(다음 회차 입력)
  rule_version    varchar(20)  NOT NULL,
  PRIMARY KEY (round_at, topic_id),               -- 상세 조회도 roundAt을 받으므로 이 키로 충분 (주제별 인덱스 없음)
  CONSTRAINT ck_assessment_score CHECK (score IS NULL OR score BETWEEN 0 AND 100),
  CONSTRAINT ck_assessment_forecast CHECK (forecast_score IS NULL OR forecast_score BETWEEN 0 AND 100),
  CONSTRAINT ck_assessment_state CHECK (state IN ('EMERGING', 'RISING', 'PEAK', 'DECLINING', 'DORMANT', 'CANDIDATE', 'INSUFFICIENT')),
  CONSTRAINT ck_assessment_nature CHECK (nature IN ('ORGANIC', 'AD_IGNITED', 'AD_DRIVEN', 'FLASH'))
) PARTITION BY RANGE (round_at);

-- 일별 집계: 매일 00:10에 최근 2일(KST)을 다시 계산해 확정한다(늦게 들어온 근거 반영). 30일 추이와 전망 평가에 쓴다
-- 파생 지표라 승인 전 30일 보관. 오늘 값은 API가 근거에서 바로 센다
CREATE TABLE analysis.topic_daily (
  day           date        NOT NULL,           -- 게시일(KST)
  topic_id      uuid        NOT NULL REFERENCES discovery.topic (topic_id),
  platform      varchar(20) NOT NULL,
  n_count       integer     NOT NULL,
  a_count       integer     NOT NULL,
  u_count       integer     NOT NULL,
  channel_count integer,                        -- Instagram은 NULL
  PRIMARY KEY (day, topic_id, platform),
  CONSTRAINT ck_tdaily_platform CHECK (platform IN ('YOUTUBE', 'INSTAGRAM'))
);
CREATE INDEX ix_topic_daily_topic ON analysis.topic_daily (topic_id, day);

-- 매일 00:00 회차 판정을 00:10에 복사한다: 전망 평가(목표일 상태)와 관심 이력에 쓴다. 승인 전 30일 보관
CREATE TABLE analysis.assessment_daily (
  topic_id     uuid        NOT NULL REFERENCES discovery.topic (topic_id),
  as_of_date   date        NOT NULL,
  state        varchar(12) NOT NULL,
  score        numeric(5,2),
  score_platforms varchar(20)[] NOT NULL DEFAULT '{}',   -- 점수에 반영한 플랫폼 (전망 평가에서 비교)
  rule_version varchar(20) NOT NULL,
  expires_at   timestamptz NOT NULL,             -- 승인 전 30일, 파생 지표 승인 후 정책 기한
  PRIMARY KEY (topic_id, as_of_date),
  CONSTRAINT ck_daily_state CHECK (state IN ('EMERGING', 'RISING', 'PEAK', 'DECLINING', 'DORMANT', 'CANDIDATE', 'INSUFFICIENT')),
  CONSTRAINT ck_daily_score CHECK (score IS NULL OR score BETWEEN 0 AND 100)
);
CREATE INDEX ix_assessment_daily_expires ON analysis.assessment_daily (expires_at);

-- 상태 변화 기록 (추가만). 관심 이력·알림의 원천. 파생 지표라 승인 전 30일 보관 (round_at 인덱스로 삭제)
CREATE TABLE analysis.state_change (
  topic_id   uuid        NOT NULL REFERENCES discovery.topic (topic_id),
  round_at   timestamptz NOT NULL,
  from_state varchar(12),
  to_state   varchar(12) NOT NULL,
  PRIMARY KEY (topic_id, round_at),
  CONSTRAINT ck_change_from CHECK (from_state IN ('EMERGING', 'RISING', 'PEAK', 'DECLINING', 'DORMANT', 'CANDIDATE', 'INSUFFICIENT')),
  CONSTRAINT ck_change_to CHECK (to_state IN ('EMERGING', 'RISING', 'PEAK', 'DECLINING', 'DORMANT', 'CANDIDATE', 'INSUFFICIENT'))
);
CREATE INDEX ix_state_change_round ON analysis.state_change (round_at);

-- 7일 전망 발표값: 매일 00:00 회차 값을 00:10 작업에서 고정한다 (UPDATE 권한 없음). 승인 전 30일 보관(평가는 발표 7일 뒤)
CREATE TABLE analysis.forecast (
  topic_id         uuid        NOT NULL REFERENCES discovery.topic (topic_id),
  as_of_date       date        NOT NULL,         -- 발표일
  horizon          varchar(3)  NOT NULL DEFAULT '7d',
  model_version    varchar(30) NOT NULL,         -- baseline-rules-v1 ...
  score            numeric(5,2),                 -- 보정 전 점수
  up_probability   numeric(5,4),                 -- 보정 모델이 시간순 검증을 통과한 뒤에만
  rank_at_issue    integer,                      -- 발표 당시 순위 (Precision@20 고정 코호트)
  platforms        varchar(20)[] NOT NULL,       -- 발표 당시 점수에 반영한 플랫폼. 목표일 조합이 다르면 판정은 MISSING
  feature_snapshot jsonb       NOT NULL,         -- 재현용 피처와 cutoff 시각
  issued_at        timestamptz NOT NULL,
  expires_at       timestamptz NOT NULL,
  PRIMARY KEY (topic_id, as_of_date, horizon, model_version),
  CONSTRAINT ck_forecast_horizon CHECK (horizon IN ('7d')),
  CONSTRAINT ck_forecast_score CHECK (score IS NULL OR score BETWEEN 0 AND 100),
  CONSTRAINT ck_forecast_prob CHECK (up_probability IS NULL OR up_probability BETWEEN 0 AND 1)
);
CREATE INDEX ix_forecast_cohort ON analysis.forecast (as_of_date, model_version, rank_at_issue);
CREATE INDEX ix_forecast_expires ON analysis.forecast (expires_at);

-- 사후 판정: 정정하면 새 행을 추가한다. PENDING은 목표일 비교로 계산하고 저장하지 않는다
CREATE TABLE analysis.forecast_result (
  topic_id      uuid        NOT NULL,
  as_of_date    date        NOT NULL,
  horizon       varchar(3)  NOT NULL,
  model_version varchar(30) NOT NULL,
  evaluated_at  timestamptz NOT NULL,
  target_date   date        NOT NULL,
  outcome       varchar(8)  NOT NULL,
  PRIMARY KEY (topic_id, as_of_date, horizon, model_version, evaluated_at),
  FOREIGN KEY (topic_id, as_of_date, horizon, model_version)
    REFERENCES analysis.forecast (topic_id, as_of_date, horizon, model_version) ON DELETE CASCADE,
  CONSTRAINT ck_forecast_outcome CHECK (outcome IN ('UP', 'NOT_UP', 'MISSING'))
);

-- 발표일·모델별 평가 집계. YouTube 데이터에서 나온 통계라 보관 범위를 확인하기 전에는 30일만 둔다
-- Precision@20 = 상위 top_k 중 UP 수 ÷ top_k_evaluated. top_k_evaluated가 0이면(모두 MISSING) NULL
-- PR-AUC는 MISSING을 뺀 발표 대상 전체의 평균 정밀도(AP, 계단식 합). 양성이 없으면 NULL
-- split: 계수를 조정한 기간(TUNE)과 보고용 평가 기간(TEST)을 나눈다(같은 데이터로 조정하고 평가하지 않음)
CREATE TABLE analysis.forecast_eval (
  as_of_date      date        NOT NULL,
  model_version   varchar(30) NOT NULL,
  split           varchar(4)  NOT NULL,          -- TUNE, TEST
  issued_count    integer     NOT NULL,          -- 발표 대상 수
  missing_count   integer     NOT NULL,          -- 그중 MISSING
  top_k           integer     NOT NULL,          -- min(20, issued_count)
  top_k_evaluated integer     NOT NULL,          -- 상위 top_k 중 MISSING이 아닌 수 (Precision@20 분모)
  precision_at_20 numeric(5,4),
  pr_auc          numeric(5,4),
  brier           numeric(6,5),                  -- 보정 확률일 때만
  evaluated_at    timestamptz NOT NULL,
  expires_at      timestamptz NOT NULL,          -- 정책 확인 전 30일
  PRIMARY KEY (as_of_date, model_version),
  CONSTRAINT ck_eval_split CHECK (split IN ('TUNE', 'TEST')),
  CONSTRAINT ck_eval_counts CHECK (missing_count BETWEEN 0 AND issued_count
                                   AND top_k = least(20, issued_count)
                                   AND top_k_evaluated BETWEEN 0 AND top_k)
);
CREATE INDEX ix_forecast_eval_expires ON analysis.forecast_eval (expires_at);

-- =====================================================================
-- query (lufilt-api): 회차 공개 포인터와 분야 표. 목록은 analysis.assessment를 바로 읽는다(같은 데이터를 두 번 쓰지 않음)
--   트렌드 목록은 새 테이블 없이 round_topic_v1을 Pod 메모리에서 정렬·필터한다. 더 오래된 회차의 커서는 그 회차를 한 번 읽어
--   로컬 캐시에 둔다(기본 키 (round_at, topic_id) 앞부분 범위라 인덱스를 따로 두지 않음)
-- =====================================================================
-- 항상 1행(id는 늘 true). 초기값이 2000-01-01이라 current_round_at에 NULL이 없다
-- 공개 = 이 행의 회차를 더 늦은 회차로 바꾸는 UPDATE
--   UPDATE query.publish_state SET current_round_at = :roundAt, published_at = now()
--    WHERE id = true AND current_round_at < :roundAt
--   0행이면 이미 반영됐거나 더 오래된 회차라 롤백하고 정상 종료한다(재시도·DLQ로 보내지 않음)
-- 이 행 잠금으로 반영 트랜잭션이 회차 순서대로 커밋되므로 알림 커서(round_at, round_seq)가 커밋 순서와 같다
-- 같은 트랜잭션의 pg_notify('lufilt_round', 회차)로 모든 Pod가 새 회차를 메모리에 올리고 알림을 보낸다
CREATE TABLE query.publish_state (
  id               boolean     PRIMARY KEY DEFAULT true,
  current_round_at timestamptz NOT NULL,
  published_at     timestamptz NOT NULL,
  CONSTRAINT ck_publish_single CHECK (id)
);
INSERT INTO query.publish_state (current_round_at, published_at)
VALUES (TIMESTAMPTZ '2000-01-01 00:00:00+09', now());

CREATE TABLE query.round_publication (
  round_at     timestamptz PRIMARY KEY,          -- lufilt-worker의 회차 결과(round_result)와 같은 값. 다른 서비스라 FK 없음
  published_at timestamptz NOT NULL,
  topic_count  integer     NOT NULL,
  delay_ms     integer     NOT NULL              -- 회차 시작부터 공개까지
);

-- 분야 이름과 표시 순서: 목록 화면의 '분야 바로가기', 메인의 '분야별 트렌드 브리핑', 목록 행과 상세의 분야 이름이 이 표를 읽는다(GET /categories)
-- category_id는 analysis.assessment.category_id와 같은 값(YouTube 카테고리 ID, 근거가 없으면 OTHER)
--   lufilt-worker 소유 값이라 FK 없음. 이 표에 없는 ID가 오면 화면은 '기타'로 보이고 바로가기에는 넣지 않는다
-- 이름·순서·표시 여부는 Flyway로만 바꾼다(앱 계정은 읽기만, 파일 끝 REVOKE). Pod는 시작할 때 읽어 메모리에 둔다
CREATE TABLE query.category (
  category_id   varchar(8)  PRIMARY KEY,          -- YouTube 카테고리 ID 또는 OTHER
  name          varchar(20) NOT NULL,             -- 화면 표시 이름
  display_order smallint    NOT NULL,             -- 바로가기·브리핑 순서 (작은 값이 앞)
  in_nav        boolean     NOT NULL DEFAULT false,   -- true면 분야 바로가기와 분야별 브리핑에 보임
  CONSTRAINT uq_category_order UNIQUE (display_order),
  CONSTRAINT ck_category_id CHECK (category_id = 'OTHER' OR category_id ~ '^[0-9]{1,4}$'),
  CONSTRAINT ck_category_order CHECK (display_order > 0)
);

-- 바로가기에 보이는 7개는 와이어프레임 순서. 나머지는 행의 분야 이름 표시용
INSERT INTO query.category (category_id, name, display_order, in_nav) VALUES
  ('26',    '노하우/스타일',   1,  true),
  ('22',    '인물/블로그',     2,  true),
  ('20',    '게임',            3,  true),
  ('10',    '음악',            4,  true),
  ('24',    '엔터테인먼트',    5,  true),
  ('17',    '스포츠',          6,  true),
  ('28',    '과학기술',        7,  true),
  ('1',     '영화/애니메이션', 8,  false),
  ('2',     '자동차/교통',     9,  false),
  ('15',    '애완동물/동물',   10, false),
  ('19',    '여행/이벤트',     11, false),
  ('23',    '코미디',          12, false),
  ('25',    '뉴스/정치',       13, false),
  ('27',    '교육',            14, false),
  ('29',    '비영리/사회운동', 15, false),
  ('OTHER', '기타',            99, false);

-- =====================================================================
-- account (lufilt-api): 회원·인증·관심 목록·알림·프로젝트
-- =====================================================================
CREATE TABLE account.workspace (
  workspace_id uuid   PRIMARY KEY DEFAULT uuidv7(),   -- billing.account_id와 같은 값
  name         varchar(100) NOT NULL,             -- 탈퇴하면 비식별 값으로 바꾸고 행은 남긴다(지갑과 결제 기록이 FK로 가리킴)
  workspace_type varchar(10) NOT NULL DEFAULT 'PERSONAL',        -- PERSONAL (TEAM은 P1)
  created_at   timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT ck_workspace_type CHECK (workspace_type IN ('PERSONAL', 'TEAM'))
);

CREATE TABLE account.app_user (
  user_id          uuid   PRIMARY KEY DEFAULT uuidv7(),
  email            varchar(254) NOT NULL UNIQUE,  -- 소문자로 정규화해 저장, 탈퇴하면 비식별 값으로 바꾼다
  display_name     varchar(30),
  password_hash    varchar(100),                  -- BCrypt 해시({bcrypt} 접두사 포함). NULL = Google로만 가입(비밀번호 재설정으로 만든다)
  password_changed_at timestamptz,
  failed_login_count smallint   NOT NULL DEFAULT 0,  -- 연속 로그인 실패 수, 성공하면 0. 인덱스가 없어 HOT 갱신
  locked_until     timestamptz,                   -- 5번 연속 실패하면 15분 뒤까지 로그인 거부(429). 비밀번호를 재설정하면 풀린다
  age_confirmed_at timestamptz  NOT NULL,         -- 만 14세 이상과 약관 동의 시각(가입을 요청한 시각)
  tokens_valid_after timestamptz,                 -- 이 시각 전에 발급한 Access Token은 거부(탈퇴, 운영자 차단, 비밀번호 변경·재설정). Pod마다 1분 캐시라 최대 1분 늦게 반영
  blocked_at       timestamptz,                   -- 운영자 차단. 차단하면 tokens_valid_after도 지금으로 바꾸고 로그인과 토큰 재발급을 거부(403)
  created_at       timestamptz  NOT NULL DEFAULT now(),
  deleted_at       timestamptz,                   -- 탈퇴 완료. 진행 중 결제·환불이 있으면 409로 거절, 진행 중 생성은 취소·예약 반환
                                                  -- 행은 남기고 이메일·이름 비식별, 비밀번호 해시 NULL, Google 연결(oauth_identity) 삭제,
                                                  -- 관심 목록·알림·프로젝트·채널 정보 삭제. 결제·원장은 5년 보관
  CONSTRAINT ck_user_email_lower CHECK (email = lower(email)),
  CONSTRAINT ck_user_login_fail CHECK (failed_login_count >= 0)
);

CREATE TABLE account.workspace_member (
  workspace_id uuid        NOT NULL REFERENCES account.workspace (workspace_id),
  user_id      uuid        NOT NULL REFERENCES account.app_user (user_id),
  role         varchar(10) NOT NULL,             -- OWNER (ADMIN·MEMBER·VIEWER는 P1)
  joined_at    timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (workspace_id, user_id),
  CONSTRAINT ck_member_role CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER', 'VIEWER'))
);
CREATE INDEX ix_member_user ON account.workspace_member (user_id);

-- 메일 토큰: 가입 확인(24시간)과 비밀번호 재설정(30분). 원문은 메일로만 보내고 해시만 저장한다 (1회용)
-- 가입 확인 토큰에는 가입 요청 때 받은 비밀번호의 해시를 함께 두고, 계정은 링크를 확인할 때 만든다
--   (남의 이메일로 먼저 가입해 두는 선점을 막는다. 확인 전에 여러 번 요청했으면 확인한 링크의 비밀번호로 만든다)
-- 사용은 조건부 UPDATE 한 번으로 원자 처리한다
--   UPDATE account.email_token SET used_at = now()
--    WHERE token_hash = :h AND purpose = :p AND used_at IS NULL AND expires_at > now()
--    RETURNING email, password_hash, user_id, created_at
-- 메일 링크는 확인 화면만 열고, 버튼을 눌러 POST를 보내야 토큰을 쓴다(메일 보안 스캐너 대비)
-- 이메일당 발송 제한(15분 3회)은 이 표의 행 수로 정하므로 만료 1일 뒤에 지운다
--   IP당 제한(1시간 20회)은 Redis 요청 제한으로 센다(가입은 409로 끝난 요청과 이메일 중복 확인도 함께 셈)
CREATE TABLE account.email_token (
  token_hash    bytea        PRIMARY KEY,
  purpose       varchar(16)  NOT NULL,           -- SIGNUP(가입 확인), PASSWORD_RESET
  email         varchar(254) NOT NULL,           -- 소문자
  password_hash varchar(100),                    -- SIGNUP만: 가입 요청 때 받은 비밀번호의 해시
  user_id       uuid         REFERENCES account.app_user (user_id),   -- PASSWORD_RESET만
  expires_at    timestamptz  NOT NULL,
  used_at       timestamptz,
  request_ip    inet         NOT NULL,
  created_at    timestamptz  NOT NULL DEFAULT now(),   -- SIGNUP이면 동의 시각(app_user.age_confirmed_at)
  CONSTRAINT ck_email_token_purpose CHECK (purpose IN ('SIGNUP', 'PASSWORD_RESET')),
  CONSTRAINT ck_email_token_fields CHECK ((purpose = 'SIGNUP') = (password_hash IS NOT NULL)
                                     AND (purpose = 'PASSWORD_RESET') = (user_id IS NOT NULL))
);
CREATE INDEX ix_email_token_expires ON account.email_token (expires_at);
CREATE INDEX ix_email_token_email ON account.email_token (email, created_at);

-- Google 로그인 (일정이 밀리면 제외). Google이 확인한 이메일(email_verified)이 기존 회원과 같으면 그 회원에 연결한다
-- 탈퇴하면 지운다(같은 Google 계정으로 다시 가입할 수 있게)
CREATE TABLE account.oauth_identity (
  provider   varchar(20)  NOT NULL,
  subject    varchar(255) NOT NULL,
  user_id    uuid         NOT NULL REFERENCES account.app_user (user_id),
  created_at timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (provider, subject)
);

-- 리프레시 토큰 회전: 토큰 행을 잠가(SELECT ... FOR UPDATE) 같은 토큰의 동시 요청을 직렬화한다
-- 회전 후 30초 안에 같은 User-Agent로 다시 오면(응답 유실 재시도) 저장해 둔 새 토큰을 돌려준다. IP는 모바일망에서 자주 바뀌어 보지 않는다
-- 새 토큰 원문은 앱 키로 암호화해 30초만 두고 지운다. 그 밖의 재사용은 같은 family 전체를 폐기한다
-- 만료 1일 뒤에 지운다(만료된 토큰은 재사용해도 거절되므로 family 확인이 필요 없음)
--   발급 14일 뒤 만료라 '만료 1일 뒤'는 발급 15일 뒤다. expires_at에는 인덱스가 없으므로 키 범위로 지운다
--   DELETE FROM account.refresh_token WHERE token_id < (SELECT uuidv7(interval '-15 days'))
CREATE TABLE account.refresh_token (
  token_id    uuid         PRIMARY KEY DEFAULT uuidv7(),
  family_id   uuid         NOT NULL,
  user_id     uuid         NOT NULL REFERENCES account.app_user (user_id),
  token_hash  bytea        NOT NULL UNIQUE,
  replaced_by uuid,                              -- 회전으로 바꾼 새 토큰. 같은 표 자기 참조라 FK를 걸면 범위 삭제 때마다 참조 확인 인덱스가 필요해 FK 없음
  grace_token_enc bytea,                         -- 회전 결과(새 토큰) 암호문. grace_until이 지나면 NULL
  grace_until timestamptz,
  client_hash bytea,                             -- User-Agent 해시(유예 재전달 확인용)
  expires_at  timestamptz  NOT NULL,             -- 14일
  rotated_at  timestamptz,
  revoked_at  timestamptz,
  created_at  timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT ck_refresh_grace CHECK ((grace_token_enc IS NULL) = (grace_until IS NULL))
);
CREATE INDEX ix_refresh_family ON account.refresh_token (family_id);
CREATE INDEX ix_refresh_user ON account.refresh_token (user_id) WHERE revoked_at IS NULL;

CREATE TABLE account.watchlist_item (
  item_id    uuid   PRIMARY KEY DEFAULT uuidv7(),
  user_id    uuid        NOT NULL REFERENCES account.app_user (user_id),
  topic_id   uuid        NOT NULL,                -- lufilt-worker 소유 주제라 FK 없음(병합하면 topic-merged 이벤트로 옮김)
  alert_mode varchar(8)  NOT NULL DEFAULT 'INSTANT',
  created_at timestamptz NOT NULL DEFAULT now(),
  removed_at timestamptz,                         -- 해제해도 행과 이력은 남긴다
  UNIQUE (user_id, topic_id),
  CONSTRAINT ck_watch_mode CHECK (alert_mode IN ('INSTANT', 'OFF'))
);
CREATE INDEX ix_watch_topic ON account.watchlist_item (topic_id) WHERE removed_at IS NULL;

-- 등록 기간: 키워드마다 열린 기간(ended_at NULL)은 1개다. 해제하면 닫고, 다시 등록하면 새로 연다
--   병합으로 이미 있는 키워드와 합칠 때도 열린 기간이 2개가 되지 않게 먼저 닫는다
CREATE TABLE account.watchlist_period (
  item_id    uuid        NOT NULL REFERENCES account.watchlist_item (item_id),
  started_at timestamptz NOT NULL,
  ended_at   timestamptz,
  PRIMARY KEY (item_id, started_at),
  CONSTRAINT ck_watch_period_range CHECK (ended_at IS NULL OR ended_at > started_at)
);
CREATE UNIQUE INDEX ux_watch_period_open ON account.watchlist_period (item_id) WHERE ended_at IS NULL;

-- 관심 이력: state_change를 복사하므로 같은 보관 기한(승인 전 30일)
CREATE TABLE account.watchlist_history (
  item_id    uuid        NOT NULL REFERENCES account.watchlist_item (item_id),
  round_at   timestamptz NOT NULL,
  from_state varchar(12),
  to_state   varchar(12) NOT NULL,
  PRIMARY KEY (item_id, round_at)
);
CREATE INDEX ix_watch_history_round ON account.watchlist_history (round_at);   -- 보관 기한 삭제

-- 알림: 회차 반영 트랜잭션에서만 한 문장(INSERT ... SELECT)으로 만든다
-- SSE 이벤트 id는 '회차 시각(초)-회차 안 순번'이다. UUIDv7 생성 순서는 커밋 순서와 다를 수 있어 커서로 쓰지 않고,
--   반영은 publish_state 행 잠금으로 회차 순서대로 커밋되므로 (round_at, round_seq)가 커밋 순서와 같다
-- Pod는 pg_notify('lufilt_round')를 받으면 자기 연결 사용자의 그 회차 알림을 user_id = ANY(...) AND round_at = :r로 한 번에 조회한다
-- 30일 지난 알림은 notification_id < (SELECT uuidv7(interval '-30 days'))로 기본 키 범위 삭제(생성 시각 = 반영 시각)
-- '주제당 6시간 1회'(종류 무관)는 생성 시각 대신 회차 시각으로 센다. 회차마다 몰아서 쓰는 표라 이 확인용 인덱스는 따로 두지 않는다
--   AND NOT EXISTS (SELECT 1 FROM account.notification n
--                    WHERE n.user_id = w.user_id AND n.topic_id = c.topic_id AND n.round_at > :roundAt - interval '6 hours')
--   회차 반영의 INSERT ... SELECT는 (round_at, round_seq) 유니크에서 최근 6시간 범위만 읽고,
--   한 사용자 확인은 ix_notification_stream (user_id, round_at, round_seq)의 좁은 범위만 읽는다(PG16 실행 계획으로 확인)
CREATE TABLE account.notification (
  notification_id uuid   PRIMARY KEY DEFAULT uuidv7(),   -- 외부 식별자(클라이언트 중복 제거)
  user_id         uuid        NOT NULL REFERENCES account.app_user (user_id),
  kind            varchar(30) NOT NULL,          -- TOPIC_STATE_CHANGED, TOPIC_SURGE
  topic_id        uuid        NOT NULL,          -- lufilt-worker 소유 주제와 회차라 FK 없음
  round_at        timestamptz NOT NULL,
  round_seq       integer     NOT NULL,          -- 회차 안 순번(row_number)
  payload         jsonb       NOT NULL,
  read_at         timestamptz,
  created_at      timestamptz NOT NULL DEFAULT now(),
  UNIQUE (user_id, kind, topic_id, round_at),
  UNIQUE (round_at, round_seq),
  CONSTRAINT ck_notification_kind CHECK (kind IN ('TOPIC_STATE_CHANGED', 'TOPIC_SURGE')),
  CONSTRAINT ck_notification_seq CHECK (round_seq > 0)
);
CREATE INDEX ix_notification_stream ON account.notification (user_id, round_at, round_seq);

-- 메일 발송: SENDING(임대)으로 넣고 보낸 뒤 SENT. 임대가 지난 SENDING은 복구 잡이 다시 보낸다
CREATE TABLE account.mail_delivery (
  kind                varchar(20) NOT NULL,      -- SIGNUP_CONFIRM, PASSWORD_RESET, WATCH_ALERT
  recipient_id        varchar(64) NOT NULL,      -- 가입 확인과 재설정 메일은 이메일 해시, 알림은 user_id. 값의 종류가 달라 FK 없음
  ref_key             varchar(64) NOT NULL,
  status              varchar(10) NOT NULL,      -- SENDING, SENT, FAILED
  attempts            smallint    NOT NULL DEFAULT 1,
  lease_until         timestamptz,
  provider_message_id varchar(200),
  updated_at          timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (kind, recipient_id, ref_key),
  CONSTRAINT ck_mail_kind CHECK (kind IN ('SIGNUP_CONFIRM', 'PASSWORD_RESET', 'WATCH_ALERT')),
  CONSTRAINT ck_mail_status CHECK (status IN ('SENDING', 'SENT', 'FAILED'))
);
CREATE INDEX ix_mail_sending ON account.mail_delivery (lease_until) WHERE status = 'SENDING';
CREATE INDEX ix_mail_updated ON account.mail_delivery (updated_at);   -- 30일 보관 후 삭제

-- Studio 프로젝트: 주제·형식은 만든 뒤 바꾸지 않는다
-- 삭제는 행을 지운다(버전과 참고 영상은 CASCADE, AI 요청은 project_id만 NULL). 소프트 삭제 컬럼은 두지 않는다
-- version이 ETag다. 초안 저장, 버전 저장, 후보 적용, 복원은 모두 WHERE version = :ifMatch로 version을 1 올리고
--   버전 행 추가와 초안 교체를 같은 트랜잭션에서 한다. 0행이면 412 (다른 기기에서 먼저 바꿈)
CREATE TABLE account.project (
  project_id   uuid         PRIMARY KEY DEFAULT uuidv7(),
  workspace_id uuid         NOT NULL REFERENCES account.workspace (workspace_id),
  topic_id     uuid         NOT NULL,            -- lufilt-worker 소유 주제라 FK 없음
  format       varchar(12)  NOT NULL,
  title        varchar(100) NOT NULL,
  status       varchar(12)  NOT NULL DEFAULT 'IN_PROGRESS',   -- IN_PROGRESS, REVIEW, DONE
  review_note  varchar(500),
  draft        jsonb        COMPRESSION lz4 NOT NULL DEFAULT '{}',  -- 기획 조건, 고른 후보, 전략, 장면, 검토 항목. 근거 수치는 저장하지 않음(조회 때 llm_result에서 붙임)
  create_key   varchar(80)  NOT NULL,            -- 생성 Idempotency-Key
  create_hash  char(64)     NOT NULL,            -- 정규화 본문 SHA-256
  version      integer      NOT NULL DEFAULT 0,
  created_at   timestamptz  NOT NULL DEFAULT now(),
  updated_at   timestamptz  NOT NULL DEFAULT now(),
  archived_at  timestamptz,                      -- 보관함
  UNIQUE (workspace_id, create_key),
  CONSTRAINT uq_project_owner UNIQUE (project_id, workspace_id),   -- 참고 영상·AI 요청의 소유자 일치 복합 FK용
  CONSTRAINT ck_project_format CHECK (format IN ('SHORTS', 'LONG_FORM', 'CAMPAIGN', 'RESEARCH')),
  CONSTRAINT ck_project_status CHECK (status IN ('IN_PROGRESS', 'REVIEW', 'DONE'))
);
CREATE INDEX ix_project_workspace ON account.project (workspace_id, created_at DESC);

-- 프로젝트 버전: 버전 저장, 후보 적용·복원 전에 현재 초안을 보관한다. 프로젝트당 최근 20개만 남긴다 (UPDATE 권한 없음)
CREATE TABLE account.project_version (
  version_id uuid        PRIMARY KEY DEFAULT uuidv7(),
  project_id uuid        NOT NULL REFERENCES account.project (project_id) ON DELETE CASCADE,
  kind       varchar(16) NOT NULL,               -- MANUAL, BEFORE_APPLY, BEFORE_RESTORE
  memo       varchar(60),
  draft      jsonb       COMPRESSION lz4 NOT NULL,
  created_by uuid        NOT NULL REFERENCES account.app_user (user_id),   -- 작성자. 사용자 행은 지우지 않아 FK 확인용 인덱스 없음
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_version_kind CHECK (kind IN ('MANUAL', 'BEFORE_APPLY', 'BEFORE_RESTORE'))
);
CREATE INDEX ix_version_project ON account.project_version (project_id, version_id DESC);

-- 프로젝트에 저장한 참고 영상. 제목은 복사하지 않고 discovery.source_item에서 읽는다(YouTube API 데이터 보관 기한 30일)
-- 원본 행이 보관 기한으로 지워졌으면 원본 링크만 보여 준다
CREATE TABLE account.project_reference (
  reference_id uuid         PRIMARY KEY DEFAULT uuidv7(),
  project_id   uuid         NOT NULL,
  workspace_id uuid         NOT NULL,
  platform     varchar(20)  NOT NULL,
  external_id  varchar(100) NOT NULL,
  created_at   timestamptz  NOT NULL DEFAULT now(),
  UNIQUE (project_id, platform, external_id),
  CONSTRAINT fk_reference_project FOREIGN KEY (project_id, workspace_id)
    REFERENCES account.project (project_id, workspace_id) ON DELETE CASCADE,
  CONSTRAINT ck_reference_platform CHECK (platform IN ('YOUTUBE', 'INSTAGRAM'))
);
CREATE INDEX ix_reference_recent ON account.project_reference (workspace_id, created_at DESC);   -- 최근 저장한 영상

-- 채널 정보: 같은 주제라도 채널마다 다른 기획이 나오도록 Studio 프롬프트에 넣는다
CREATE TABLE account.channel_profile (
  workspace_id  uuid         PRIMARY KEY REFERENCES account.workspace (workspace_id),
  category_id   varchar(8),                      -- YouTube 카테고리 ID
  audience      varchar(100),                    -- 주 시청층 (예: 20대 직장인)
  tone          varchar(30),                     -- 말투
  sample_titles text[]       NOT NULL DEFAULT '{}',  -- 최근 영상 제목
  updated_at    timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT ck_profile_titles CHECK (cardinality(sample_titles) <= 10)
);

-- =====================================================================
-- admin (lufilt-api): 운영자·정책 플래그·명령·감사 기록
-- =====================================================================
-- 운영자 역할: REVIEWER(검수 큐, 사전), ADMIN(정책 플래그, DLQ 재처리, 주제 병합, 운영자 관리). 모든 /admin 요청은 audit_log에 남긴다
-- 사용자 행은 지우지 않으므로(탈퇴는 비식별 처리) 이를 가리키는 FK(granted_by, updated_by, requested_by)에는 확인용 인덱스를 두지 않는다
CREATE TABLE admin.operator (
  user_id        uuid        PRIMARY KEY REFERENCES account.app_user (user_id),
  role           varchar(10) NOT NULL,
  totp_secret    bytea,                          -- 운영자 화면을 여는 C 단계부터 (앱 키로 암호화)
  last_totp_step bigint      NOT NULL DEFAULT 0, -- 같은 30초 구간 코드 재사용 방지
  granted_by     uuid        NOT NULL REFERENCES account.app_user (user_id),
  granted_at     timestamptz NOT NULL DEFAULT now(),
  revoked_at     timestamptz,
  CONSTRAINT ck_operator_role CHECK (role IN ('REVIEWER', 'ADMIN'))
);

-- 정책 플래그: 바꾸는 트랜잭션에서 pg_notify('lufilt_policy')로 모든 Pod에 알린다
--   받은 Pod는 플래그를 다시 읽고 회차 메모리 스냅샷을 다시 만들며 Caffeine·Redis 조회 캐시를 비운다
--   공개 API는 CDN에 캐시하지 않으므로(CloudFront는 정적 파일만) 지울 외부 캐시가 없다
-- lufilt-worker(정제, 광고 판별, 점수·전망 계산, 보관 기한 정리)와 lufilt-collector(Instagram 수집)는 policy_flag_v1 뷰로 읽는다
-- 정책 버전(AI 요청 해시와 생성 입력에 넣는 값) = 플래그 전체의 max(updated_at)
-- 초기값은 모두 false(정책 확인 전). 개발 환경은 개발용 Flyway 스크립트로 켠다
CREATE TABLE admin.policy_flag (
  flag_key   varchar(60) PRIMARY KEY,
  flag_value jsonb       NOT NULL,              -- value는 JPQL 예약어(VALUE)와 겹쳐서 피함
  updated_by uuid        REFERENCES account.app_user (user_id),   -- NULL = 초기값(시스템)
  updated_at timestamptz NOT NULL DEFAULT now()
);
INSERT INTO admin.policy_flag (flag_key, flag_value, updated_by) VALUES
  ('youtube.topic_extraction',  'false', NULL),     -- 제목·설명·해시태그에서 주제 추출
  ('youtube.ad_classification', 'false', NULL),     -- 광고 표시 판별
  ('youtube.derived_scores',    'false', NULL),     -- 점수·순위·전망 공개, 교차 플랫폼 결합
  ('youtube.llm_input',         'false', NULL),     -- 제목·설명을 외부 LLM 입력으로 전달
  ('naver.paid_features',       'false', NULL),
  ('naver.llm_input',           'false', NULL),
  ('naver.export',              'false', NULL),
  ('instagram.enabled',         'false', NULL);     -- Meta 승인 전에는 공개 화면에서 숨김

CREATE TABLE admin.admin_command (
  command_id     uuid        PRIMARY KEY DEFAULT uuidv7(),
  target_service varchar(20) NOT NULL,           -- lufilt-worker, lufilt-collector
  kind           varchar(30) NOT NULL,           -- REVIEW_ALIAS(검수 큐 승인·거절), EDIT_TOPIC(이름·설명·종류), MERGE_TOPIC, BLOCK_TOPIC,
                                                 -- EDIT_DICTIONARY, REPLAY_DLQ(DEAD 실패 이벤트 재처리). 결과는 command-applied 이벤트로 받아 기록
  payload        jsonb       NOT NULL,
  status         varchar(10) NOT NULL DEFAULT 'PENDING',   -- PENDING, APPLIED, FAILED
  requested_by   uuid        NOT NULL REFERENCES account.app_user (user_id),
  created_at     timestamptz NOT NULL DEFAULT now(),
  applied_at     timestamptz,
  result         jsonb,
  CONSTRAINT ck_command_target CHECK (target_service IN ('lufilt-worker', 'lufilt-collector')),
  CONSTRAINT ck_command_kind CHECK (kind IN ('REVIEW_ALIAS', 'EDIT_TOPIC', 'MERGE_TOPIC', 'BLOCK_TOPIC',
                                             'EDIT_DICTIONARY', 'REPLAY_DLQ')),
  CONSTRAINT ck_command_status CHECK (status IN ('PENDING', 'APPLIED', 'FAILED'))
);
CREATE INDEX ix_command_pending ON admin.admin_command (created_at) WHERE status = 'PENDING';

-- 운영자 접속·변경 기록 (추가만, 1년 이상 보관)
CREATE TABLE admin.audit_log (
  audit_id    uuid   PRIMARY KEY DEFAULT uuidv7(),
  actor_id    uuid        NOT NULL,              -- FK 없음: 권한 없는 접근 시도도 남겨야 한다. target은 종류(target_type)와 값으로 저장
  action      varchar(40) NOT NULL,              -- LOGIN, SETUP_TOTP, VIEW(목록과 조회), VIEW_USER(회원 상세),
                                                 --   명령 종류(REVIEW_ALIAS, EDIT_DICTIONARY, EDIT_TOPIC, MERGE_TOPIC, BLOCK_TOPIC, REPLAY_DLQ),
                                                 --   SET_POLICY_FLAG, SET_FEATURE_MODEL, BLOCK_USER, UNBLOCK_USER, GRANT_CREDIT,
                                                 --   RESOLVE_ORDER, FORCE_REFUND, GRANT_ROLE, REVOKE_ROLE
  target_type varchar(30) NOT NULL,
  target_id   varchar(64) NOT NULL,
  detail      jsonb,
  client_ip   inet        NOT NULL,
  created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_actor ON admin.audit_log (actor_id, created_at DESC);

-- =====================================================================
-- billing (lufilt-api): 요금·크레딧·LLM 요청·결제
-- 결제 기록(주문·환불·지급분·요청·예약·원장)은 5년 보관 뒤 자식부터 지운다
--   원장·예약·피드백·사용량 → 요청(대본·다시 만들기 요청을 원본보다 먼저) → 환불·지급분 → 주문
--   원장은 앱 계정에 DELETE 권한이 없으므로 이 삭제는 파티션 관리처럼 SECURITY DEFINER 함수로만 한다(필요해지면 Flyway로 추가)
--   부모를 지울 때 FK 확인이 자식 테이블을 인덱스로 찾도록 참조 컬럼마다 인덱스를 둔다
-- 지갑·가격·상품은 지우지 않으므로 이를 참조하는 컬럼에는 FK 확인용 인덱스를 따로 두지 않는다
-- =====================================================================
CREATE TABLE billing.plan (
  plan_code         varchar(20) PRIMARY KEY,
  monthly_credits   integer     NOT NULL,
  rpm_limit         integer     NOT NULL,        -- 분당 AI 요청 수
  max_streams       integer     NOT NULL,        -- 동시 스트림 수
  daily_call_limits jsonb       NOT NULL,        -- {"CONTENT_IDEA": 3}
  CONSTRAINT ck_plan_limits CHECK (monthly_credits >= 0 AND rpm_limit > 0 AND max_streams > 0)
);
INSERT INTO billing.plan VALUES ('FREE', 30, 10, 1, '{"CONTENT_IDEA": 3, "SCRIPT": 3}');

-- 2단계 생성: CONTENT_IDEA(전략 후보 3개, 짧은 JSON) → SCRIPT(고른 후보 1개의 대본)
CREATE TABLE billing.feature_price (
  feature_code   varchar(30) NOT NULL,
  price_version  integer     NOT NULL,
  max_outputs    smallint    NOT NULL,           -- 한 요청에서 만드는 결과 수 (전략 3, 대본 1)
  base_credits   integer     NOT NULL,           -- 모두 완료됐을 때 차감량 (예약할 양)
  charge_table   integer[]   NOT NULL,           -- 완료 개수별 차감 [0개, 1개, ...]. 정산은 요청의 price_version 값을 쓴다
  max_in_tokens  integer     NOT NULL,
  max_out_tokens integer     NOT NULL,
  effective_from timestamptz NOT NULL,
  PRIMARY KEY (feature_code, price_version),
  CONSTRAINT ck_price_feature CHECK (feature_code IN ('CONTENT_IDEA', 'SCRIPT')),
  CONSTRAINT ck_price_table CHECK (
    cardinality(charge_table) = max_outputs + 1 AND charge_table[1] = 0 AND
    charge_table[cardinality(charge_table)] = base_credits)
);
INSERT INTO billing.feature_price (feature_code, price_version, max_outputs, base_credits, charge_table,
                                   max_in_tokens, max_out_tokens, effective_from) VALUES
  ('CONTENT_IDEA', 1, 3, 2, '{0,1,1,2}', 8000, 1500, TIMESTAMPTZ '2026-12-01 00:00:00+09'),
  ('SCRIPT',       1, 1, 3, '{0,3}',     6000, 3000, TIMESTAMPTZ '2026-12-01 00:00:00+09');

CREATE TABLE billing.model_price (                -- 원가 단가 (micro-USD / 100만 토큰)
  model                varchar(60) NOT NULL,
  price_version        integer     NOT NULL,
  in_per_mtok          bigint      NOT NULL,
  out_per_mtok         bigint      NOT NULL,
  cache_read_per_mtok  bigint      NOT NULL,
  cache_write_per_mtok bigint      NOT NULL,
  effective_from       timestamptz NOT NULL,
  PRIMARY KEY (model, price_version)
);

-- 기능별 모델 설정: 평가셋 결과로 운영 API에서 바꾼다 (배포 없이)
-- 전략은 다양하게(온도 높게), 대본은 근거에서 벗어나지 않게(온도 낮게)
-- 단가(model_price)가 있는 모델만 설정한다. 단가 없는 모델로 바꾸면 호출 뒤 llm_usage 기록이 FK로 실패해 원가가 빠진다
--   설정할 때 확인한 단가 버전을 함께 저장한다. 원가 계산은 호출 시점에 유효한 단가로 한다(llm_usage.model_price_version)
--   복합 FK는 MATCH SIMPLE이라 한쪽만 NULL이면 확인하지 않으므로 ck_feature_fallback으로 대체 모델과 단가 버전을 함께 채우거나 비운다
CREATE TABLE billing.feature_model (
  feature_code           varchar(30)  PRIMARY KEY,
  model                  varchar(60)  NOT NULL,          -- 기본 모델 (작은 모델)
  model_price_version    integer      NOT NULL,          -- 설정할 때 확인한 단가 버전
  fallback_model         varchar(60),                    -- 검증에 두 번 실패하면 1회 전환
  fallback_price_version integer,
  prompt_version         varchar(30)  NOT NULL,
  temperature            numeric(3,2) NOT NULL,
  updated_at             timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT fk_feature_model_price FOREIGN KEY (model, model_price_version)
    REFERENCES billing.model_price (model, price_version),
  CONSTRAINT fk_feature_fallback_price FOREIGN KEY (fallback_model, fallback_price_version)
    REFERENCES billing.model_price (model, price_version),
  CONSTRAINT ck_feature_fallback CHECK ((fallback_model IS NULL) = (fallback_price_version IS NULL)),
  CONSTRAINT ck_model_feature CHECK (feature_code IN ('CONTENT_IDEA', 'SCRIPT')),
  CONSTRAINT ck_model_temperature CHECK (temperature BETWEEN 0 AND 1)
);

CREATE TABLE billing.credit_wallet (
  account_id uuid        PRIMARY KEY REFERENCES account.workspace (workspace_id),
                                                 -- 가입 트랜잭션에서 워크스페이스와 함께 만들고 그달 무료 지급분을 바로 넣는다. 탈퇴해도 행은 남긴다
  balance    bigint      NOT NULL DEFAULT 0,     -- 지급분 잔여 합계 (예약분 포함)
  reserved   bigint      NOT NULL DEFAULT 0,     -- 진행 중 요청·환불에 묶인 양
  version    bigint      NOT NULL DEFAULT 0,
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_wallet_amounts CHECK (balance >= 0 AND reserved >= 0 AND reserved <= balance)
) WITH (fillfactor = 90);                        -- 잔액 갱신이 잦아 HOT 업데이트 공간을 남긴다

CREATE TABLE billing.credit_grant (
  grant_id   uuid   PRIMARY KEY DEFAULT uuidv7(),
  account_id uuid        NOT NULL REFERENCES billing.credit_wallet (account_id),
  source     varchar(20) NOT NULL,               -- PLAN_MONTHLY, PURCHASE, PROMO
  grant_key  varchar(80) NOT NULL UNIQUE,        -- monthly:{accountId}:{yyyy-MM}, order:{orderId}, promo:{Idempotency-Key}
  amount     bigint      NOT NULL,
  remaining  bigint      NOT NULL,
  held       bigint      NOT NULL DEFAULT 0,     -- 이 지급분에서 예약된 양
  expires_at timestamptz,                        -- 무료 지급분은 다음 달 1일, NULL = 만료 없음
  order_id   uuid,                               -- 이용권 구매 주문
  unit_price_krw numeric(10,4) NOT NULL DEFAULT 0, -- 크레딧 1개 매출 단가: 무료·프로모션 0, 구매는 주문 금액 ÷ 지급량
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_grant_owner UNIQUE (grant_id, account_id),   -- 예약·원장이 같은 소유자의 지급분만 가리키게 한다
  CONSTRAINT ck_grant_amounts CHECK (amount > 0 AND remaining >= 0 AND remaining <= amount
                                     AND held >= 0 AND held <= remaining),
  CONSTRAINT ck_grant_source CHECK (source IN ('PLAN_MONTHLY', 'PURCHASE', 'PROMO')),
  CONSTRAINT ck_grant_order CHECK ((source = 'PURCHASE') = (order_id IS NOT NULL)),
  CONSTRAINT ck_grant_price CHECK (unit_price_krw >= 0 AND (source <> 'PURCHASE' OR unit_price_krw > 0))
) WITH (fillfactor = 90);                        -- 예약·차감 갱신이 잦아 HOT 업데이트 공간을 남긴다
CREATE UNIQUE INDEX ux_grant_order ON billing.credit_grant (order_id) WHERE order_id IS NOT NULL;  -- 결제 1건당 지급 1회
-- 무료 지급: 가입 트랜잭션에서 그달 몫을 넣고, 매달 1일 00:05 작업이 만료 처리 뒤 탈퇴하지 않은 워크스페이스에 새 달 몫을 넣는다
--   grant_key(monthly:{accountId}:{yyyy-MM})가 유일해 가입과 겹치거나 작업을 다시 돌려도 한 달에 1번만 지급된다
--   (INSERT ... ON CONFLICT (grant_key) DO NOTHING으로 넣고, 행이 들어간 경우에만 지갑과 원장(GRANT)을 바꾼다)
-- 예약은 만료되지 않은 지급분(expires_at IS NULL OR expires_at > now())에서 만료가 빠른 것부터 잡는다
-- 만료 잡(매일 00:05): 만료된 지급분의 예약되지 않은 양(remaining − held)만 EXPIRE하고 remaining = held로 둔다
--   예약분은 정산이 끝날 때까지 남긴다. 그 예약이 반환(RELEASE)되면 잔액으로 돌리지 않고 바로 EXPIRE한다
-- 예약·차감으로 자주 바뀌는 remaining, held는 인덱스와 인덱스 조건에 넣지 않는다(넣으면 HOT 갱신이 안 됨)
--   남은 양(remaining > held)은 계정의 유효한 지급분을 인덱스로 찾은 뒤 거른다
-- 만료 잡은 처리가 끝난 지급분까지 읽지 않도록 만료 시각이 최근 35일 안인 행만 본다(매달 1일 만료, 잡이 멈췄던 날까지 여유)
--   WHERE expires_at > now() - interval '35 days' AND expires_at <= now() AND remaining > held
CREATE INDEX ix_grant_consume ON billing.credit_grant (account_id, expires_at, grant_id);
CREATE INDEX ix_grant_expiring ON billing.credit_grant (expires_at) WHERE expires_at IS NOT NULL;

-- 생성 요청 상태: RESERVED(크레딧 예약) → STREAMING(작업자가 임대를 잡고 생성) → SUCCEEDED·FAILED·CANCELLED·EXPIRED(정산 완료)
-- 상태 전이는 모두 조건부 UPDATE라 취소와 완료가 동시에 와도 먼저 커밋한 쪽만 반영된다
-- 정산이 끝난 상태(SUCCEEDED·FAILED·CANCELLED·EXPIRED)는 차감량(charged_credits, 0 포함)과 정산 시각(settled_at)이 반드시 있다(ck_request_settled)
-- 실행권(fencing): 임대를 잡을 때마다 attempt를 1 올리고 새 lease_token을 넣는다. 결과 확정과 임대 갱신(10초마다)은
--   실행권이 그대로일 때만 한다. 1행이 바뀌면 같은 트랜잭션에서 결과 저장과 정산, 0행이면 결과를 버리고 생성을 멈춘다
--   UPDATE billing.llm_request SET status = 'SUCCEEDED', charged_credits = :c, settled_at = now(), input_snapshot = NULL
--    WHERE request_id = :id AND status = 'STREAMING' AND attempt = :attempt AND lease_token = :token
-- 생성 입력(input_snapshot): 예약 트랜잭션에서 입력 전체를 저장하고, 첫 실행과 재실행 모두 이 값으로만 프롬프트를 만든다
--   그사이 프로젝트, 채널 정보, 모델 설정이 바뀌어도 처음 입력 그대로 다시 만든다. 정산하는 트랜잭션에서 NULL로 지운다
--   (플랫폼 데이터와 프로젝트 내용을 요청 행과 함께 5년 보관하지 않음)
-- 복구 잡(30초마다): 임대가 끝난 STREAMING과 만든 지 30초 넘은 RESERVED를 찾아, attempt < 2면 실행권을 새로 잡아
--   input_snapshot으로 다시 실행하고 아니면 EXPIRED로 닫고 예약을 반환한다. 공급자 호출은 멱등이 아니라 원가가 두 번 들 수 있다
--   input_snapshot에 담긴 LLM 입력 플래그 중 지금 꺼진 것이 있으면 다시 실행하지 않고 EXPIRED로 닫는다
-- 요청 행은 정산 근거라 원장과 같이 5년 보관한다. 생성 결과(llm_result, idea_candidate)는 YouTube 데이터로 만든 값이라 30일만 둔다
CREATE TABLE billing.llm_request (
  request_id       uuid        PRIMARY KEY DEFAULT uuidv7(),
  account_id       uuid        NOT NULL REFERENCES billing.credit_wallet (account_id),
  project_id       uuid,                         -- 같은 워크스페이스의 프로젝트만(복합 FK). 프로젝트를 지우면 NULL
  topic_id         uuid,                         -- lufilt-worker 소유 주제라 FK 없음(ID만 저장)
  feature_code     varchar(30) NOT NULL,
  prompt_version   varchar(30) NOT NULL,         -- 프롬프트 템플릿 버전 (평가셋 점수와 원가를 비교하는 단위)
  parent_request_id uuid,                        -- SCRIPT: 전략 후보를 만든 요청(같은 소유자의 CONTENT_IDEA만, 복합 FK)
  candidate_no     smallint,                     -- SCRIPT: 고른 후보 번호. 후보(idea_candidate)는 생성 결과라 FK 대신
                                                 --   요청을 만드는 트랜잭션에서 존재를 확인한다
  parent_feature_code varchar(30) GENERATED ALWAYS AS
    (CASE WHEN parent_request_id IS NOT NULL THEN 'CONTENT_IDEA' END) STORED,   -- 부모 요청 종류 확인용
  regenerated_from uuid,                         -- 다시 만들기 원본(같은 소유자, 같은 기능만, 복합 FK). 이전 결과를 피할 안으로 넣음
  idempotency_key  varchar(80) NOT NULL,         -- 워크스페이스 안에서 유일, 요청 행이 있는 동안 유효
  request_hash     char(64)    NOT NULL,         -- 정규화 본문 + 채널 정보 + 정책 버전(policy_flag의 max(updated_at))의 SHA-256. 같은 키에 다른 해시면 409
  status           varchar(12) NOT NULL,         -- RESERVED, STREAMING, SUCCEEDED, FAILED, CANCELLED, EXPIRED
  input_snapshot   jsonb       COMPRESSION lz4,  -- 생성 입력 전체(근거, 지표, 채널 정보, 프로젝트 내용, 모델 설정, 그때의 LLM 입력 플래그)
                                                 --   RESERVED, STREAMING일 때만 있고 정산하면 NULL
  price_version    integer     NOT NULL,
  reserved_credits bigint      NOT NULL,
  charged_credits  bigint,
  completed_count  smallint    NOT NULL DEFAULT 0,   -- 검증을 통과한 후보 수
  cache_hit        boolean     NOT NULL DEFAULT false,
  lease_token      uuid,                         -- 실행권 토큰. 임대 30초, 생성 중 10초마다 갱신 (heartbeat)
  lease_until      timestamptz,
  attempt          smallint    NOT NULL DEFAULT 0,   -- 실행 시도 횟수
  created_at       timestamptz NOT NULL DEFAULT now(),   -- 예약 시각
  started_at       timestamptz,                  -- 작업 시작 시각
  settled_at       timestamptz,                  -- 정산 시각
  UNIQUE (account_id, idempotency_key),
  CONSTRAINT uq_request_owner UNIQUE (request_id, account_id),   -- 예약·원장·피드백의 소유자 일치용
  CONSTRAINT uq_request_owner_feature UNIQUE (request_id, account_id, feature_code),   -- 부모·다시 만들기 참조용
  CONSTRAINT fk_request_price FOREIGN KEY (feature_code, price_version)
    REFERENCES billing.feature_price (feature_code, price_version),
  CONSTRAINT fk_request_project FOREIGN KEY (project_id, account_id)
    REFERENCES account.project (project_id, workspace_id) ON DELETE SET NULL (project_id),
  CONSTRAINT fk_request_parent FOREIGN KEY (parent_request_id, account_id, parent_feature_code)
    REFERENCES billing.llm_request (request_id, account_id, feature_code),
  CONSTRAINT fk_request_regenerated FOREIGN KEY (regenerated_from, account_id, feature_code)
    REFERENCES billing.llm_request (request_id, account_id, feature_code),
  CONSTRAINT ck_request_attempt CHECK (attempt BETWEEN 0 AND 3),
  CONSTRAINT ck_request_status CHECK (status IN ('RESERVED', 'STREAMING', 'SUCCEEDED', 'FAILED', 'CANCELLED', 'EXPIRED')),
  CONSTRAINT ck_request_snapshot CHECK ((status IN ('RESERVED', 'STREAMING')) = (input_snapshot IS NOT NULL)),
  CONSTRAINT ck_request_settled CHECK ((status IN ('RESERVED', 'STREAMING')) = (settled_at IS NULL)
                                       AND (settled_at IS NULL) = (charged_credits IS NULL)),
  CONSTRAINT ck_request_feature CHECK (feature_code IN ('CONTENT_IDEA', 'SCRIPT')),
  CONSTRAINT ck_request_script CHECK ((feature_code = 'SCRIPT') = (parent_request_id IS NOT NULL)
                                      AND (parent_request_id IS NULL) = (candidate_no IS NULL)
                                      AND (candidate_no IS NULL OR candidate_no BETWEEN 1 AND 3)),
  CONSTRAINT ck_request_count CHECK (completed_count BETWEEN 0 AND 3),
  CONSTRAINT ck_request_credits CHECK (reserved_credits >= 0 AND
    (charged_credits IS NULL OR charged_credits BETWEEN 0 AND reserved_credits))
) WITH (fillfactor = 90);
-- 임대 갱신(10초마다 lease_until)이 인덱스 컬럼을 건드리지 않아 HOT 업데이트가 되도록 lease_until은 인덱스에 넣지 않는다
CREATE INDEX ix_request_open ON billing.llm_request (created_at) WHERE status IN ('RESERVED', 'STREAMING');
CREATE INDEX ix_request_project ON billing.llm_request (project_id, created_at DESC) WHERE project_id IS NOT NULL;
CREATE INDEX ix_request_parent ON billing.llm_request (parent_request_id, candidate_no)
  WHERE parent_request_id IS NOT NULL;                                                 -- 후보별 대본, 재생성 비율
CREATE INDEX ix_request_regenerated ON billing.llm_request (regenerated_from) WHERE regenerated_from IS NOT NULL;
CREATE INDEX ix_request_account ON billing.llm_request (account_id, created_at DESC);  -- 분당·하루 요청 한도
-- 결과 재사용: 같은 워크스페이스(account_id)의 24시간 안 같은 request_hash만. 다른 워크스페이스 결과는 쓰지 않는다
--   정책 버전이 해시에 들어가 정책이 바뀌면 재사용하지 않는다. 다시 만들기는 본문이 달라 재사용하지 않는다
CREATE INDEX ix_request_reuse ON billing.llm_request (account_id, request_hash, created_at DESC)
  WHERE status = 'SUCCEEDED';

-- 지급분별 예약. 요청 또는 환불 중 하나에 묶인다
-- 정산은 요청(환불)을 확정하는 트랜잭션에서 그 예약을 한 번에 닫는다. 차감량을 만료가 빠른 지급분의 예약부터 채우고 나머지는 반환한다
--   예: 2크레딧 예약(한 지급분) → 1크레딧 차감이면 captured_amount 1, 반환 1(amount − captured_amount)
--   상태: HELD(정산 전) → CAPTURED(1개 이상 차감, 나머지는 반환) 또는 RELEASED(전부 반환)
--   지급분은 held −= amount, remaining −= captured_amount. 원장은 차감 합계(CAPTURE)와 반환 합계(RELEASE)를 요청마다 한 줄씩 남긴다
--   만료된 지급분의 반환분은 잔액으로 돌리지 않고 바로 EXPIRE한다(credit_grant 설명)
CREATE TABLE billing.credit_hold (
  hold_id    uuid   PRIMARY KEY DEFAULT uuidv7(),
  grant_id   uuid        NOT NULL,
  account_id uuid        NOT NULL,
  request_id uuid,
  refund_id  uuid,                               -- 환불 FK는 refund 뒤 ALTER
  amount     bigint      NOT NULL,              -- 예약한 양
  captured_amount bigint NOT NULL DEFAULT 0,    -- 차감한 양. 반환한 양은 amount − captured_amount
  status     varchar(10) NOT NULL DEFAULT 'HELD', -- HELD, CAPTURED, RELEASED
  created_at timestamptz NOT NULL DEFAULT now(),
  settled_at timestamptz,
  CONSTRAINT fk_hold_grant FOREIGN KEY (grant_id, account_id) REFERENCES billing.credit_grant (grant_id, account_id),
  CONSTRAINT fk_hold_request FOREIGN KEY (request_id, account_id) REFERENCES billing.llm_request (request_id, account_id),
  CONSTRAINT ck_hold_amount CHECK (amount > 0 AND captured_amount BETWEEN 0 AND amount),
  CONSTRAINT ck_hold_captured CHECK ((status = 'CAPTURED') = (captured_amount > 0)),
  CONSTRAINT ck_hold_owner CHECK ((request_id IS NULL) <> (refund_id IS NULL)),
  CONSTRAINT ck_hold_status CHECK (status IN ('HELD', 'CAPTURED', 'RELEASED')),
  CONSTRAINT ck_hold_settled CHECK ((status = 'HELD') = (settled_at IS NULL))
);
CREATE INDEX ix_hold_request ON billing.credit_hold (request_id) WHERE request_id IS NOT NULL;
CREATE INDEX ix_hold_refund ON billing.credit_hold (refund_id) WHERE refund_id IS NOT NULL;
CREATE INDEX ix_hold_grant ON billing.credit_hold (grant_id);
CREATE INDEX ix_hold_open ON billing.credit_hold (account_id) WHERE status = 'HELD';   -- 대사(지갑 예약량 = HELD 예약 합계)

CREATE TABLE billing.llm_usage (                  -- 제공사 호출 시도마다 1행 (재시도 포함)
  request_id          uuid        NOT NULL REFERENCES billing.llm_request (request_id),
  attempt_no          smallint    NOT NULL,
  provider            varchar(20) NOT NULL,
  model               varchar(60) NOT NULL,
  model_price_version integer     NOT NULL,
  input_tokens        integer     NOT NULL DEFAULT 0,
  output_tokens       integer     NOT NULL DEFAULT 0,
  cache_read_tokens   integer     NOT NULL DEFAULT 0,
  cache_write_tokens  integer     NOT NULL DEFAULT 0,
  cost_micro_usd      bigint      NOT NULL,
  ttft_ms             integer,
  latency_ms          integer,
  error_code          varchar(40),
  created_at          timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (request_id, attempt_no),
  CONSTRAINT fk_usage_price FOREIGN KEY (model, model_price_version)
    REFERENCES billing.model_price (model, price_version)   -- 단가를 먼저 넣어야 호출 기록을 남길 수 있다
);
CREATE INDEX ix_usage_created ON billing.llm_usage (created_at);  -- LLM 일 원가 합계

-- 30일 지나면 request_id < (SELECT uuidv7(interval '-30 days'))로 삭제. 생성 기록에서 30일 지난 요청은 결과 없이 보인다
-- 근거 수치(sample_count, ad_ratio)는 정산 때 input_snapshot에서 옮긴다. 초안 조회 때 source.requestId로 붙여 보여 주고,
-- 생성 30일 뒤 이 행과 함께 사라진다(초안에는 저장하지 않음, 논리 백업에서도 데이터 제외)
CREATE TABLE billing.llm_result (                 -- 검증을 통과한 결과만, 정산과 같은 트랜잭션
  request_id   uuid        PRIMARY KEY REFERENCES billing.llm_request (request_id),
  candidates   jsonb       COMPRESSION lz4 NOT NULL,   -- 전략 후보 배열 또는 대본 1개
  evidence_ids text[]      NOT NULL,
  sample_count integer,                                -- 기간 안 광고 표시 없는 영상·게시물 수. 입력에 없으면 NULL
  ad_ratio     numeric(5,4),                           -- 광고 표시 비율 A ÷ (A + N). 분모 0이면 NULL
  created_at   timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_result_sample CHECK (sample_count >= 0),
  CONSTRAINT ck_result_ratio CHECK (ad_ratio BETWEEN 0 AND 1)
);

-- 전략 후보 색인: 같은 주제의 최근 7일 후보와 제목이 너무 비슷하면(글자 2-gram 유사도, lufilt-api에서 계산) 그 후보만 다시 만들고,
-- 많이 나간 각도는 덜 뽑는다. 30일 지나면 request_id < (SELECT uuidv7(interval '-30 days'))로 삭제
CREATE TABLE billing.idea_candidate (
  request_id   uuid         NOT NULL REFERENCES billing.llm_request (request_id),
  candidate_no smallint     NOT NULL,
  topic_id     uuid         NOT NULL,
  angle        varchar(12)  NOT NULL,            -- 정보, 후기·비교, 따라 하기, 경험담, 참여, 반대 시각, 실험, 모음
  title        varchar(200) NOT NULL,
  created_at   timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (request_id, candidate_no),
  CONSTRAINT ck_idea_no CHECK (candidate_no BETWEEN 1 AND 3),
  CONSTRAINT ck_idea_angle CHECK (angle IN ('INFO', 'REVIEW', 'HOWTO', 'STORY', 'CHALLENGE', 'DEBATE', 'EXPERIMENT', 'RANKING'))
);
CREATE INDEX ix_idea_topic ON billing.idea_candidate (topic_id, created_at DESC) INCLUDE (angle, title);

-- 결과 평가: 프롬프트 버전별 품질을 사용자 반응으로도 본다
CREATE TABLE billing.llm_feedback (
  request_id uuid        PRIMARY KEY,
  account_id uuid        NOT NULL,
  rating     smallint    NOT NULL,              -- 1 좋아요, -1 싫어요
  reason     varchar(20),                       -- 싫어요 이유
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT fk_feedback_request FOREIGN KEY (request_id, account_id)
    REFERENCES billing.llm_request (request_id, account_id),
  CONSTRAINT ck_feedback_rating CHECK (rating IN (1, -1)),
  CONSTRAINT ck_feedback_reason CHECK (reason IN ('INACCURATE', 'GENERIC', 'AWKWARD', 'OFF_FORMAT', 'OTHER')),
  CONSTRAINT ck_feedback_reason_rating CHECK (reason IS NULL OR rating = -1)   -- 이유는 싫어요에만(좋아요로 바꾸면 비움)
);

-- 이용권: 사면 크레딧(코인)을 지급하고, 다 쓰면 다시 산다(충전)
CREATE TABLE billing.product (
  product_id  varchar(30) NOT NULL,
  version     integer     NOT NULL,
  name        varchar(60) NOT NULL,
  price_krw   integer     NOT NULL,
  credits     integer     NOT NULL,              -- 구매하면 지급하는 크레딧
  active      boolean     NOT NULL DEFAULT true,
  PRIMARY KEY (product_id, version),
  CONSTRAINT ck_product_amounts CHECK (price_krw > 0 AND credits > 0)
);

-- 상태 전이는 허용된 이전 상태에서만 한다(UPDATE ... WHERE status IN (허용 상태), 0행이면 바꾸지 않음)
--   CREATED → APPROVING(만료 전만) | EXPIRED
--   APPROVING → PAID | FAILED | UNKNOWN(PG 응답이 끊김)
--   UNKNOWN → PAID | FAILED | REVIEW
--   PAID → REFUNDED | PARTIALLY_REFUNDED | REVIEW
--   PARTIALLY_REFUNDED, FAILED, EXPIRED → REVIEW (대사에서 PG 상태와 다를 때)
--   REVIEW → 운영자가 PG 상태에 맞춰 닫는다
-- 웹훅·복구 잡은 PG 조회로 현재 상태를 확인한 뒤 위 전이만 적용한다. 늦게 온 승인 웹훅은 REFUNDED를 되돌리지 못한다
-- 승인: PG 조회로 금액·주문을 확인한 뒤 한 트랜잭션에서 주문 행 잠금 → APPROVING·UNKNOWN일 때만 지급분 생성·지갑 갱신·원장 기록 → PAID
--   승인 응답과 웹훅이 같이 와도 주문 행 잠금과 ux_grant_order 때문에 한 번만 지급된다
-- 복구 잡(1분마다): 1분 넘은 APPROVING·UNKNOWN을 PG 조회로 확정한다(PG 승인 뒤 DB 저장 실패, Pod 종료 대비)
-- 잠금 순서(모든 결제·환불·크레딧 작업 공통): 주문 → 지갑 → 지급분 → 예약. PG 호출은 트랜잭션 밖에서 작업별 멱등키로
CREATE TABLE billing.payment_order (
  order_id         uuid        PRIMARY KEY DEFAULT uuidv7(),
  account_id       uuid        NOT NULL REFERENCES billing.credit_wallet (account_id),
  product_id       varchar(30) NOT NULL,
  product_version  integer     NOT NULL,
  product_snapshot jsonb       NOT NULL,         -- 구매 시점 가격·혜택
  amount_krw       integer     NOT NULL,         -- 서버가 상품 가격으로 정한다
  status           varchar(20) NOT NULL,         -- CREATED, APPROVING, PAID, FAILED, UNKNOWN, EXPIRED, REFUNDED, PARTIALLY_REFUNDED, REVIEW
  pg_provider      varchar(20),
  pg_payment_key   varchar(200),
  receipt_url      varchar(500),                 -- PG 영수증 주소(승인 응답에서 저장). 결제 내역 화면에서 연다
  idempotency_key  varchar(80) NOT NULL,
  expires_at       timestamptz NOT NULL,         -- 생성 후 15분
  created_at       timestamptz NOT NULL DEFAULT now(),
  approved_at      timestamptz,
  updated_at       timestamptz NOT NULL DEFAULT now(),
  UNIQUE (account_id, idempotency_key),
  CONSTRAINT uq_order_owner UNIQUE (order_id, account_id),   -- 지급분·환불·원장의 소유자 일치용
  FOREIGN KEY (product_id, product_version) REFERENCES billing.product (product_id, version),
  CONSTRAINT ck_order_amount CHECK (amount_krw > 0),
  CONSTRAINT ck_order_status CHECK (status IN ('CREATED', 'APPROVING', 'PAID', 'FAILED', 'UNKNOWN',
                                               'EXPIRED', 'REFUNDED', 'PARTIALLY_REFUNDED', 'REVIEW'))
);
CREATE UNIQUE INDEX ux_order_pg_key ON billing.payment_order (pg_provider, pg_payment_key) WHERE pg_payment_key IS NOT NULL;
CREATE INDEX ix_order_recover ON billing.payment_order (updated_at) WHERE status IN ('APPROVING', 'UNKNOWN', 'REVIEW');
CREATE INDEX ix_order_account ON billing.payment_order (account_id, created_at DESC);

-- PG 웹훅 원문: 받으면 저장하고 즉시 2xx, 본문은 믿지 않고 PG 조회 API로 다시 확인한다
CREATE TABLE billing.payment_event (
  event_id     uuid         PRIMARY KEY DEFAULT uuidv7(),
  provider     varchar(20)  NOT NULL,
  event_key    varchar(200) NOT NULL,
  order_id     uuid,                            -- FK 없음: 서명 검증 뒤 먼저 저장하고 처리 단계에서 주문과 맞춘다(못 찾으면 IGNORED와 알림)
  raw          jsonb        NOT NULL,
  signature_ok boolean      NOT NULL,
  status       varchar(10)  NOT NULL DEFAULT 'RECEIVED',  -- RECEIVED, VERIFIED, IGNORED, FAILED
  received_at  timestamptz  NOT NULL DEFAULT now(),
  processed_at timestamptz,
  UNIQUE (provider, event_key),
  CONSTRAINT ck_payment_event_status CHECK (status IN ('RECEIVED', 'VERIFIED', 'IGNORED', 'FAILED'))
);
CREATE INDEX ix_payment_event_order ON billing.payment_event (order_id) WHERE order_id IS NOT NULL;   -- 대사

-- 환불: 그 결제로 받은 크레딧을 안 썼으면 전액, 일부 썼으면 남은 구매 크레딧만큼
--   (결제 금액 × 남은 크레딧 ÷ 지급 크레딧, 원 단위 내림). 무료·프로모션 지급분과 예약 중인 크레딧은 대상이 아니다
-- 절차: 지갑을 잠근 트랜잭션에서 금액과 회수 크레딧을 정하고 회수분을 예약(HOLDING) → 트랜잭션 밖 PG 취소
--   → 성공하면 회수 확정(SUCCEEDED), 실패하면 예약 해제(FAILED), 응답이 끊기면 UNKNOWN으로 두고 PG 조회로 확정
-- 운영자 강제 취소나 외부 취소(PG 관리자 화면 등)로 회수할 크레딧이 모자라면 남은 만큼만 회수하고 REVIEW로 둔다
--   (지갑은 음수가 되지 않음). 외부 취소는 웹훅·대사로 발견하며 PG를 다시 부르지 않고 회수만 한다
CREATE TABLE billing.refund (
  refund_id       uuid        PRIMARY KEY DEFAULT uuidv7(),
  order_id        uuid        NOT NULL,
  account_id      uuid        NOT NULL,
  amount_krw      integer,                       -- REVIEW 단계에서는 NULL
  credits         bigint      NOT NULL DEFAULT 0,
  status          varchar(12) NOT NULL,          -- REQUESTED, HOLDING, SUCCEEDED, FAILED, UNKNOWN, REVIEW
  origin          varchar(12) NOT NULL DEFAULT 'USER',   -- USER, OPERATOR, PG_EXTERNAL
  idempotency_key varchar(80) NOT NULL UNIQUE,   -- 크레딧 회수와 PG 취소에 같은 키
  pg_cancel_key   varchar(200),
  created_at      timestamptz NOT NULL DEFAULT now(),
  completed_at    timestamptz,
  CONSTRAINT uq_refund_owner UNIQUE (refund_id, account_id),
  CONSTRAINT fk_refund_order FOREIGN KEY (order_id, account_id) REFERENCES billing.payment_order (order_id, account_id),
  CONSTRAINT ck_refund_amount CHECK (amount_krw IS NULL OR amount_krw >= 0),
  CONSTRAINT ck_refund_status CHECK (status IN ('REQUESTED', 'HOLDING', 'SUCCEEDED', 'FAILED', 'UNKNOWN', 'REVIEW')),
  CONSTRAINT ck_refund_origin CHECK (origin IN ('USER', 'OPERATOR', 'PG_EXTERNAL'))
);
CREATE INDEX ix_refund_order ON billing.refund (order_id);   -- 주문별 환불 내역, FK
CREATE UNIQUE INDEX ux_refund_open ON billing.refund (order_id)
  WHERE status IN ('REQUESTED', 'HOLDING', 'UNKNOWN', 'REVIEW');      -- 주문당 진행 중 환불 1건
ALTER TABLE billing.credit_hold
  ADD CONSTRAINT fk_hold_refund FOREIGN KEY (refund_id, account_id) REFERENCES billing.refund (refund_id, account_id);
ALTER TABLE billing.credit_grant
  ADD CONSTRAINT fk_grant_order FOREIGN KEY (order_id, account_id) REFERENCES billing.payment_order (order_id, account_id);

-- 추가 전용 원장 (UPDATE·DELETE 권한 회수). 매일 지갑 = 원장 합계를 대사한다
-- 모든 원장 기록은 지갑 행을 잠근 트랜잭션에서 한다. balance_after는 그 트랜잭션의 UPDATE ... RETURNING balance 값이고
--   이용 내역 화면의 '잔액'이다. 대사에서 계정별 마지막 balance_after = 지갑 잔액도 확인한다
CREATE TABLE billing.credit_ledger (
  entry_id        uuid   PRIMARY KEY DEFAULT uuidv7(),
  account_id      uuid         NOT NULL,
  entry_type      varchar(10)  NOT NULL,
  balance_delta   bigint       NOT NULL,
  reserved_delta  bigint       NOT NULL,
  balance_after   bigint       NOT NULL,         -- 이 항목을 반영한 뒤 지갑 잔액
  request_id      uuid,
  grant_id        uuid,
  order_id        uuid,
  refund_id       uuid,
  idempotency_key varchar(120) NOT NULL UNIQUE,  -- 예: reserve:{requestId}, settle:{requestId}(차감), release:{requestId}(반환),
                                                 --   expire:{holdId}(만료된 지급분의 반환분)
  memo            varchar(200),
  created_at      timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT fk_ledger_wallet  FOREIGN KEY (account_id) REFERENCES billing.credit_wallet (account_id),
  CONSTRAINT fk_ledger_grant   FOREIGN KEY (grant_id, account_id) REFERENCES billing.credit_grant (grant_id, account_id),
  CONSTRAINT fk_ledger_request FOREIGN KEY (request_id, account_id) REFERENCES billing.llm_request (request_id, account_id),
  CONSTRAINT fk_ledger_order   FOREIGN KEY (order_id, account_id) REFERENCES billing.payment_order (order_id, account_id),
  CONSTRAINT fk_ledger_refund  FOREIGN KEY (refund_id, account_id) REFERENCES billing.refund (refund_id, account_id),
  CONSTRAINT ck_ledger_balance CHECK (balance_after >= 0),
  CONSTRAINT ck_ledger_type CHECK (entry_type IN
    ('GRANT', 'RESERVE', 'CAPTURE', 'RELEASE', 'EXPIRE', 'REFUND', 'ADJUST')),
  -- 종류별 부호: 지급은 잔액만 늘고, 예약은 예약만 늘고, 차감은 잔액과 예약이 같은 양만큼 준다
  CONSTRAINT ck_ledger_sign CHECK (CASE entry_type
    WHEN 'GRANT'   THEN balance_delta > 0 AND reserved_delta = 0
    WHEN 'RESERVE' THEN balance_delta = 0 AND reserved_delta > 0
    WHEN 'CAPTURE' THEN balance_delta < 0 AND reserved_delta = balance_delta
    WHEN 'RELEASE' THEN balance_delta = 0 AND reserved_delta < 0
    WHEN 'EXPIRE'  THEN balance_delta < 0 AND reserved_delta = 0
    WHEN 'REFUND'  THEN balance_delta < 0 AND reserved_delta <= 0
    ELSE balance_delta <> 0 OR reserved_delta <> 0 END),
  CONSTRAINT ck_ledger_ref CHECK (
    (entry_type NOT IN ('GRANT', 'EXPIRE') OR grant_id IS NOT NULL) AND
    (entry_type NOT IN ('RESERVE', 'CAPTURE', 'RELEASE') OR request_id IS NOT NULL OR refund_id IS NOT NULL) AND
    (entry_type <> 'REFUND' OR refund_id IS NOT NULL))
);
CREATE INDEX ix_ledger_account ON billing.credit_ledger (account_id, entry_id DESC);
CREATE INDEX ix_ledger_order ON billing.credit_ledger (order_id) WHERE order_id IS NOT NULL;   -- 결제 대사
CREATE INDEX ix_ledger_request ON billing.credit_ledger (request_id) WHERE request_id IS NOT NULL;
CREATE INDEX ix_ledger_grant ON billing.credit_ledger (grant_id) WHERE grant_id IS NOT NULL;
CREATE INDEX ix_ledger_refund ON billing.credit_ledger (refund_id) WHERE refund_id IS NOT NULL;

-- 마진은 매일 기능·프롬프트 버전별로 집계: 예약별 차감량(credit_hold.captured_amount) × 지급분 단가 − llm_usage 원가(원화 환산)
CREATE TABLE billing.usage_daily (                -- 이용 내역 화면용 일 집계
  account_id     uuid        NOT NULL REFERENCES billing.credit_wallet (account_id),
  usage_date     date        NOT NULL,           -- KST
  feature_code   varchar(30) NOT NULL,
  calls          integer     NOT NULL,
  credits        bigint      NOT NULL,
  input_tokens   bigint      NOT NULL,
  output_tokens  bigint      NOT NULL,
  cost_micro_usd bigint      NOT NULL,
  PRIMARY KEY (account_id, usage_date, feature_code)
);

-- =====================================================================
-- 일 파티션 관리: 워커는 이 함수만 실행한다 (SECURITY DEFINER, 대상 테이블 고정)
-- 파티션을 만들고 지울 때는 부모 테이블에 ACCESS EXCLUSIVE 잠금이 필요하다. 5초 안에 못 잡으면 이번 실행은 실패로 끝내
--   다른 쿼리를 오래 막지 않고, 다음 날 다시 한다(7일 앞까지 만들어 두므로 여유가 있다)
-- =====================================================================
CREATE FUNCTION public.lufilt_ensure_daily_partitions(parent regclass, first_day date, days integer)
RETURNS integer
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp SET lock_timeout = '5s' AS $$
DECLARE
  nsp     text;
  rel     text;
  d       date;
  part    text;
  created integer := 0;
BEGIN
  IF parent NOT IN ('signal.video_stat'::regclass, 'analysis.round_metric'::regclass,
                    'analysis.round_topic_input'::regclass, 'analysis.assessment'::regclass) THEN
    RAISE EXCEPTION 'partition maintenance not allowed for %', parent;
  END IF;
  IF days < 1 OR days > 31 THEN
    RAISE EXCEPTION 'days must be between 1 and 31';
  END IF;
  SELECT n.nspname, c.relname INTO nsp, rel
    FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
   WHERE c.oid = parent;
  FOR i IN 0 .. days - 1 LOOP
    d := first_day + i;
    part := rel || '_' || to_char(d, 'YYYYMMDD');
    IF to_regclass(format('%I.%I', nsp, part)) IS NULL THEN
      -- KST 자정 기준 하루
      EXECUTE format('CREATE TABLE %I.%I PARTITION OF %I.%I FOR VALUES FROM (%L) TO (%L)',
                     nsp, part, nsp, rel,
                     d::timestamp AT TIME ZONE 'Asia/Seoul',
                     (d + 1)::timestamp AT TIME ZONE 'Asia/Seoul');
      created := created + 1;
    END IF;
  END LOOP;
  RETURN created;
END $$;

CREATE FUNCTION public.lufilt_drop_daily_partitions(parent regclass, before_day date)
RETURNS integer
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp SET lock_timeout = '5s' AS $$
DECLARE
  r       record;
  dropped integer := 0;
BEGIN
  IF parent NOT IN ('signal.video_stat'::regclass, 'analysis.round_metric'::regclass,
                    'analysis.round_topic_input'::regclass, 'analysis.assessment'::regclass) THEN
    RAISE EXCEPTION 'partition maintenance not allowed for %', parent;
  END IF;
  -- 재처리 잡은 pg_advisory_lock_shared(hashtext('lufilt.partition'))를 잡고 돈다. 잡혀 있으면 이번에는 지우지 않는다
  IF NOT pg_try_advisory_xact_lock(hashtext('lufilt.partition')) THEN
    RETURN 0;
  END IF;
  FOR r IN
    SELECT n.nspname, c.relname
      FROM pg_inherits i
      JOIN pg_class c     ON c.oid = i.inhrelid
      JOIN pg_namespace n ON n.oid = c.relnamespace
     WHERE i.inhparent = parent
       AND c.relname ~ '_[0-9]{8}$'
       AND to_date(right(c.relname, 8), 'YYYYMMDD') < before_day
  LOOP
    EXECUTE format('DROP TABLE %I.%I', r.nspname, r.relname);
    dropped := dropped + 1;
  END LOOP;
  RETURN dropped;
END $$;

-- 첫 배포 시 어제부터 9일치 파티션을 만든다. 이후 매일 04:10 lufilt-worker 잡이 7일 앞까지 만들고, 보관 기한(2일)이 지난 파티션을 지운다
SELECT public.lufilt_ensure_daily_partitions(t, (now() AT TIME ZONE 'Asia/Seoul')::date - 1, 9)
  FROM unnest(ARRAY['signal.video_stat', 'analysis.round_metric', 'analysis.round_topic_input',
                    'analysis.assessment']::regclass[]) AS t;

-- =====================================================================
-- 교차 스키마 조회 뷰: 다른 서비스가 읽어도 되는 컬럼만 공개한다(이름 끝 _v1 = 계약 버전)
-- 컬럼을 바꿀 때는 _v2를 만들고 읽는 쪽이 옮긴 뒤 _v1을 지운다(expand → contract). 서비스를 나눌 때는 이 뷰를 API로 바꾼다
-- =====================================================================
-- lufilt-api가 읽는 뷰
CREATE VIEW analysis.round_topic_v1 AS                  -- 판정 결과와 카드(입력을 고정할 때 만든 값)
SELECT a.round_at, a.topic_id, a.category_id, a.state, a.score, a.score_delta, a.score_platforms, a.forecast_score, a.nature,
       a.ad_ratio, a.unknown_ratio, a.n_1d, a.n_1d_prev, a.n_7d, a.n_7d_prev, a.channels_7d, a.is_new, a.first_seen_at,
       a.surge_score, a.surge_ratio, a.is_surge, a.platform_states, a.reasons, i.card, a.rule_version
  FROM analysis.assessment a
  JOIN analysis.round_topic_input i ON i.round_at = a.round_at AND i.topic_id = a.topic_id;
CREATE VIEW analysis.round_result_v1 AS
SELECT round_at, status, coverage, transitions_held, finished_at FROM analysis.round_result;
CREATE VIEW analysis.state_change_v1 AS
SELECT topic_id, round_at, from_state, to_state FROM analysis.state_change;
CREATE VIEW analysis.topic_daily_v1 AS
SELECT day, topic_id, platform, n_count, a_count, u_count, channel_count FROM analysis.topic_daily;
CREATE VIEW analysis.forecast_v1 AS
SELECT topic_id, as_of_date, horizon, model_version, score, up_probability, rank_at_issue, platforms, issued_at
  FROM analysis.forecast;
CREATE VIEW analysis.forecast_result_v1 AS                -- 정정된 경우 가장 최근 판정만
SELECT DISTINCT ON (topic_id, as_of_date, horizon, model_version)
       topic_id, as_of_date, horizon, model_version, target_date, outcome, evaluated_at
  FROM analysis.forecast_result
 ORDER BY topic_id, as_of_date, horizon, model_version, evaluated_at DESC;
CREATE VIEW analysis.forecast_eval_v1 AS
SELECT as_of_date, model_version, split, issued_count, missing_count, top_k, top_k_evaluated,
       precision_at_20, pr_auc, brier, evaluated_at
  FROM analysis.forecast_eval;
CREATE VIEW analysis.round_metric_v1 AS                 -- 상세 화면의 플랫폼별 수치
SELECT round_at, topic_id, platform, n_1d, a_1d, u_1d, n_1d_prev, n_7d, a_7d, u_7d, n_7d_prev, channels_7d
  FROM analysis.round_metric;
CREATE VIEW analysis.failed_event_v1 AS                  -- 운영 화면의 실패 이벤트 목록(원문 제외). 재처리 키는 (topic, partition_no, topic_uuid, kafka_offset)
SELECT topic, partition_no, topic_uuid, kafka_offset, event_key, collected_at, status, attempts, next_attempt_at, last_error, failed_at
  FROM analysis.failed_event;
CREATE VIEW discovery.topic_v1 AS
SELECT topic_id, canonical_name, description, entity_type, category_id, status, merged_into, first_seen_at, first_published_at
  FROM discovery.topic;
CREATE VIEW discovery.topic_alias_v1 AS
SELECT topic_id, alias_text, normalized_key FROM discovery.topic_alias;
CREATE VIEW discovery.evidence_v1 AS
SELECT e.topic_id, e.platform, e.external_id, e.channel_id, e.published_at, e.ad_label, e.is_backfill, e.collected_at,
       s.url, s.title, s.channel_title, s.media_type, s.like_count, s.comment_count, s.availability
  FROM discovery.evidence e
  JOIN discovery.source_item s ON s.platform = e.platform AND s.external_id = e.external_id;
CREATE VIEW discovery.item_v1 AS                          -- 참고 영상 제목 표시(보관 기한이 지나면 행이 없음)
SELECT platform, external_id, channel_id, channel_title, url, title, published_at, ad_label, availability FROM discovery.source_item;
CREATE VIEW discovery.alias_candidate_v1 AS              -- 운영 화면의 검수 큐
SELECT candidate_id, normalized_key, alias_text, suggested_topic_id, similarity, seen_count, status, created_at, reviewed_at
  FROM discovery.alias_candidate;
CREATE VIEW discovery.dict_entry_v1 AS                   -- 운영 화면의 사전: 용어마다 가장 최근 행(끈 항목은 active false)
SELECT DISTINCT ON (kind, term) entry_id, kind, term, version, active, created_at
  FROM discovery.dict_entry
 ORDER BY kind, term, version DESC;
CREATE VIEW signal.search_index_v1 AS
SELECT topic_id, bucket_date, request_id, ratio FROM signal.search_index;
-- lufilt-collector가 읽는 뷰: 통계·재생 확인 대상 영상, NAVER 검색어로 쓸 주제 이름(topic_v1)
CREATE VIEW discovery.item_target_v1 AS
SELECT platform, external_id, published_at, availability, last_checked_at, miss_count FROM discovery.source_item;
-- lufilt-worker가 읽는 뷰: 회차 마감 기록, 추적 채널(판정 알고리즘 탭 9), 해시태그가 추적하는 주제(탭 5)
CREATE VIEW collection.round_run_v1 AS
SELECT round_at, cutoff_at, status, closed_at, coverage FROM collection.round_run;
CREATE VIEW collection.round_offset_v1 AS
SELECT round_at, topic, partition_no, topic_uuid, end_offset FROM collection.round_offset;
CREATE VIEW collection.tracked_channel_v1 AS
SELECT channel_id, category_id, status, selected_at, dropped_at FROM collection.tracked_channel;
CREATE VIEW collection.ig_hashtag_v1 AS
SELECT hashtag, kind, active, topic_id, window_started_at FROM collection.ig_hashtag;
-- lufilt-worker와 lufilt-collector가 읽는 뷰: 정책 플래그(바꾼 운영자는 빼고 공개)
CREATE VIEW admin.policy_flag_v1 AS
SELECT flag_key, flag_value, updated_at FROM admin.policy_flag;

-- =====================================================================
-- 서비스 역할과 권한: 자기 스키마는 읽기·쓰기, 다른 서비스의 데이터는 _v1 뷰만 읽기
-- 로그인 계정은 인프라에서 만들고 이 역할을 부여한다. 마이그레이션 계정(lufilt_migrator)과 분리한다
-- =====================================================================
DO $$
DECLARE
  r text;
BEGIN
  FOREACH r IN ARRAY ARRAY['lufilt_collector', 'lufilt_worker', 'lufilt_api'] LOOP
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) THEN
      EXECUTE format('CREATE ROLE %I NOLOGIN', r);
    END IF;
  END LOOP;
END $$;

DO $$
DECLARE
  g record;
BEGIN
  FOR g IN SELECT * FROM (VALUES
      ('collection', 'lufilt_collector', 'rw'),
      ('discovery',  'lufilt_worker',    'rw'),
      ('signal',     'lufilt_worker',    'rw'),
      ('analysis',   'lufilt_worker',    'rw'),
      ('query',      'lufilt_api',       'rw'),
      ('account',    'lufilt_api',       'rw'),
      ('admin',      'lufilt_api',       'rw'),
      ('billing',    'lufilt_api',       'rw')
    ) AS v(schema_name, role_name, mode)
  LOOP
    EXECUTE format('GRANT USAGE ON SCHEMA %I TO %I', g.schema_name, g.role_name);
    IF g.mode = 'rw' THEN
      EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA %I TO %I', g.schema_name, g.role_name);
      EXECUTE format('GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA %I TO %I', g.schema_name, g.role_name);
      EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA %I GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO %I', g.schema_name, g.role_name);
      EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA %I GRANT USAGE, SELECT ON SEQUENCES TO %I', g.schema_name, g.role_name);
    END IF;
  END LOOP;
END $$;

-- 다른 서비스가 읽는 조회 뷰만 권한을 준다(테이블 권한 없음)
GRANT USAGE ON SCHEMA analysis, discovery, signal TO lufilt_api;
GRANT SELECT ON analysis.round_topic_v1, analysis.round_metric_v1, analysis.round_result_v1, analysis.state_change_v1,
                analysis.topic_daily_v1, analysis.forecast_v1, analysis.forecast_result_v1, analysis.forecast_eval_v1,
                analysis.failed_event_v1, discovery.topic_v1, discovery.topic_alias_v1, discovery.evidence_v1, discovery.item_v1,
                discovery.alias_candidate_v1, discovery.dict_entry_v1, signal.search_index_v1 TO lufilt_api;
GRANT USAGE ON SCHEMA discovery TO lufilt_collector;
GRANT SELECT ON discovery.item_target_v1, discovery.topic_v1 TO lufilt_collector;
GRANT USAGE ON SCHEMA collection TO lufilt_worker;
GRANT SELECT ON collection.round_run_v1, collection.round_offset_v1, collection.tracked_channel_v1, collection.ig_hashtag_v1
  TO lufilt_worker;
GRANT USAGE ON SCHEMA admin TO lufilt_worker, lufilt_collector;
GRANT SELECT ON admin.policy_flag_v1 TO lufilt_worker, lufilt_collector;

-- 추가 전용·불변 테이블
REVOKE UPDATE, DELETE ON billing.credit_ledger FROM lufilt_api;
-- 가격은 버전으로만 바꾼다(지난 정산 재현). 새 가격은 새 버전을 INSERT하고, 상품은 판매 여부(active)만 바꾼다
REVOKE UPDATE, DELETE ON billing.feature_price, billing.model_price, billing.product FROM lufilt_api;
GRANT UPDATE (active) ON billing.product TO lufilt_api;
-- 분야 표는 Flyway로만 바꾼다(앱은 읽기만)
REVOKE INSERT, UPDATE, DELETE ON query.category FROM lufilt_api;

-- 만든 뒤 바뀌면 안 되는 값은 컬럼 단위로만 UPDATE를 연다
-- (프로젝트의 주제·형식, 주문 금액·상품, 지급량, 요청의 예약량·가격 버전, 예약 행의 예약량)
REVOKE UPDATE ON account.project, billing.payment_order, billing.credit_grant, billing.llm_request, billing.credit_hold FROM lufilt_api;
GRANT UPDATE (title, status, review_note, draft, version, updated_at, archived_at) ON account.project TO lufilt_api;
REVOKE UPDATE ON account.project_version FROM lufilt_api;
GRANT UPDATE (status, pg_provider, pg_payment_key, receipt_url, approved_at, updated_at) ON billing.payment_order TO lufilt_api;
GRANT UPDATE (remaining, held) ON billing.credit_grant TO lufilt_api;
GRANT UPDATE (status, charged_credits, completed_count, lease_token, lease_until, attempt, started_at, settled_at, input_snapshot)
  ON billing.llm_request TO lufilt_api;
GRANT UPDATE (captured_amount, status, settled_at) ON billing.credit_hold TO lufilt_api;
REVOKE UPDATE, DELETE ON admin.audit_log FROM lufilt_api;
REVOKE UPDATE ON analysis.forecast, analysis.forecast_result, analysis.state_change FROM lufilt_worker;
REVOKE UPDATE, DELETE ON discovery.dict_entry FROM lufilt_worker;   -- 사전은 버전마다 행을 추가만 한다

-- 파티션 관리 함수는 워커만 실행한다
REVOKE EXECUTE ON FUNCTION public.lufilt_ensure_daily_partitions(regclass, date, integer) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION public.lufilt_drop_daily_partitions(regclass, date) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.lufilt_ensure_daily_partitions(regclass, date, integer) TO lufilt_worker;
GRANT EXECUTE ON FUNCTION public.lufilt_drop_daily_partitions(regclass, date) TO lufilt_worker;
