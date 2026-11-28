import {ApiError} from './client';
export function describeError(error:unknown):string{
 if(error instanceof ApiError){
  const labels:Record<string,string>={BILLING_IN_PROGRESS:'진행 중인 결제나 환불이 있습니다. 처리가 끝난 뒤 탈퇴할 수 있습니다.',ACCOUNT_BLOCKED:'사용이 제한된 계정입니다.',WORKSPACE_REQUIRED:'작업실 정보를 확인할 수 없습니다. 다시 로그인해 주세요.',TOKEN_EXPIRED:'로그인 정보가 만료되었습니다.',EMAIL_LINK_INVALID:'인증 링크가 만료되었거나 이미 사용되었습니다.',INVALID_CREDENTIALS:'이메일 또는 비밀번호를 확인해 주세요.',EMAIL_ALREADY_EXISTS:'이미 가입된 이메일입니다. 로그인해 주세요.',VALIDATION_FAILED:'입력값을 확인해 주세요.',CONSENT_REQUIRED:'가입에 필요한 동의를 확인해 주세요.',SOURCE_RESTRICTED:'데이터 이용 정책에 따라 제한된 기능입니다.',CREDIT_INSUFFICIENT:'사용 가능한 크레딧이 부족합니다.',EDIT_CONFLICT:'다른 곳에서 수정되었습니다. 초안을 유지하고 최신 버전을 확인해 주세요.',CURSOR_MISMATCH:'조회 조건이 바뀌었습니다. 처음부터 다시 확인해 주세요.',SNAPSHOT_EXPIRED:'이 회차의 보관 기간이 지났습니다. 현재 회차를 확인해 주세요.',TOPIC_REMOVED:'공개가 종료된 키워드입니다.',DB_UNAVAILABLE:'일부 서비스가 일시적으로 중단되었습니다.',DB_BUSY:'서버가 요청을 처리 중입니다. 잠시 후 다시 시도해 주세요.',GENERATION_IN_PROGRESS:'진행 중인 생성이 있습니다. 생성 기록을 다시 확인해 주세요.',IDEMPOTENCY_CONFLICT:'동일한 요청 키에 다른 입력값이 사용되었습니다.'};
  if(labels[error.code])return labels[error.code];
  if(error.status===401)return '로그인이 필요합니다.';
  if(error.status===403)return '이 기능을 사용할 권한이 없습니다.';
  if(error.status===404)return '요청한 항목을 찾을 수 없습니다.';
  if(error.status===429)return '요청 횟수 제한에 도달했습니다. 잠시 후 다시 시도해 주세요.';
  if(error.status>=500)return '서비스 응답이 지연되고 있습니다. 다시 시도해 주세요.';
  return `요청을 처리할 수 없습니다. (${error.status})`;
 }
 return '데이터를 불러오지 못했습니다. 네트워크 연결 또는 응답 형식을 확인해 주세요.';
}
export function retryAt(error:unknown,now=Date.now()):number{
 if(!(error instanceof ApiError)||![429,503].includes(error.status)||!error.retryAfter)return 0;
 const raw=error.retryAfter.trim();const value=/^\d+$/.test(raw)?now+Number(raw)*1000:Date.parse(raw);
 return Number.isFinite(value)?Math.max(now,value):0;
}
