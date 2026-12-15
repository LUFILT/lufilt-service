/**
 * 서비스 사이 메시지를 잃지 않고 한 번만 처리하는 도구(outbox, 멱등 소비, 재시도, 기록 정리, 이벤트 봉투).
 * 업무 코드, 토픽 이름, 오류 코드는 두지 않는다(설계 1.10, ArchitectureTest로 검사).
 */
package com.lufilt.messaging;
