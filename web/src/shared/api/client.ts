// 운영 API의 인증 정보는 브라우저 메모리에만 보관한다.
export class ApiError extends Error {
  constructor(public readonly status:number,public readonly code:string, message:string,public readonly retryAfter:string|null=null){super(message);this.name='ApiError';}
}
export function object(value:unknown):Record<string,unknown>{if(typeof value!=='object'||value===null||Array.isArray(value))throw new Error('응답 형식이 올바르지 않습니다.');return Object.fromEntries(Object.entries(value));}
export function text(value:unknown):string{if(typeof value!=='string')throw new Error('문자열 필드가 누락되었습니다.');return value;}
export function numberOrNull(value:unknown):number|null{if(value==null)return null;if(typeof value!=='number'||!Number.isFinite(value))throw new Error('수치 필드 형식 오류');return value;}
export function list(value:unknown):unknown[]{if(!Array.isArray(value))throw new Error('목록 응답 형식 오류');return value;}
export function query(params:Record<string,string|number|boolean|undefined>):string{const p=new URLSearchParams();Object.entries(params).forEach(([k,v])=>{if(v!==undefined&&v!=='')p.set(k,String(v));});return p.size?'?'+p.toString():'';}
export function uuid():string{return crypto.randomUUID();}
/** 브라우저 URL 정규화로 /api/v1 밖으로 이탈하는 경로를 허용하지 않는다. */
export function apiRequestUrl(origin:string,path:string):URL {
  if(!path.startsWith('/')||path.startsWith('//')||/[\\#\u0000-\u0020\u007f]/.test(path))throw new Error('잘못된 API 경로');
  const url=new URL(`${origin}/api/v1${path}`);
  const pathname=path.split('?')[0];
  if(url.origin!==origin||url.pathname!==`/api/v1${pathname}`||/%(?:2f|5c|25|00)/i.test(pathname))throw new Error('잘못된 API 경로');
  return url;
}
export interface RequestOptions {method?:'GET'|'POST'|'PATCH'|'PUT'|'DELETE';body?:unknown;signal?:AbortSignal;auth?:boolean;workspace?:boolean;idempotencyKey?:string;etag?:string;lastEventId?:string;stream?:boolean;refreshOnExpired?:boolean}
export interface SessionSnapshot {authenticated:boolean;revision:number;workspaceId:string|null}
export type ApiTransport = (url:string, init:RequestInit)=>Promise<Response>;
export class ApiClient {
  private token:string|null=null;
  private workspaceId:string|null=null;
  private refreshPromise:Promise<void>|null=null;
  private epoch=0;
  private logoutPending=false;
  private listeners=new Set<()=>void>();
  private restrictionListeners=new Set<()=>void>();
  subscribeSourceRestriction=(listener:()=>void)=>{this.restrictionListeners.add(listener);return()=>{this.restrictionListeners.delete(listener);};};
  private notifySourceRestriction(){this.restrictionListeners.forEach(listener=>listener());}
  private sessionController=new AbortController();
  private snapshot:SessionSnapshot={authenticated:false,revision:0,workspaceId:null};
  private readonly origin:string;
  constructor(origin:string, private readonly transport:ApiTransport=(url,init)=>fetch(url,init)){const url=new URL(origin);if(!['https:','http:'].includes(url.protocol)||url.username||url.password||url.pathname!=='/'||url.search||url.hash)throw new Error('API Origin은 http(s) origin만 허용합니다.');this.origin=url.origin;}
  // OAuth는 /api/v1 외부의 서버 경로로 브라우저가 이동한다.
  googleAuthorizationUrl(consent:boolean):string{return `${this.origin}/oauth2/authorization/google?consent=${consent}`;}
  getSession=()=>this.snapshot;
  subscribe=(listener:()=>void)=>{this.listeners.add(listener);return()=>{this.listeners.delete(listener);};};
  private publish(){this.snapshot={authenticated:!!this.token,revision:this.epoch,workspaceId:this.workspaceId};this.listeners.forEach(l=>l());}
  private invalidate(){this.epoch++;this.sessionController.abort();this.sessionController=new AbortController();}
  setSession(token:string,workspaceId:string|null=null,expectedRevision=this.epoch){if(expectedRevision!==this.epoch||this.logoutPending)throw new Error('종료된 세션');this.invalidate();this.token=token;this.workspaceId=workspaceId;this.publish();}
  clearSession(){this.invalidate();this.token=null;this.workspaceId=null;this.refreshPromise=null;this.publish();}
  setWorkspace(workspaceId:string|null){if(!this.token)throw new ApiError(401,'LOGIN_REQUIRED','로그인이 필요합니다.');if(workspaceId===this.workspaceId)return;this.invalidate();this.workspaceId=workspaceId;this.publish();}
  async refresh():Promise<void>{
    if(this.logoutPending)throw new Error('로그아웃 중입니다.');if(this.refreshPromise)return this.refreshPromise;
    const epoch=this.epoch;
    const task=(async()=>{const response=await this.send('/auth/refresh',{method:'POST'},false);const result=object(await response.json());if(epoch!==this.epoch||this.logoutPending)throw new Error('종료된 세션');const wasAuthenticated=!!this.token;this.token=text(result.accessToken);if(!wasAuthenticated)this.publish();})();
    this.refreshPromise=task;
    try{await task;}catch(e){if(epoch===this.epoch)this.clearSession();throw e;}finally{if(this.refreshPromise===task)this.refreshPromise=null;}
  }
  async send(path:string,opts:RequestOptions={},allowRefresh=true):Promise<Response>{
    const url=apiRequestUrl(this.origin,path);
    opts.signal?.throwIfAborted();
    if(opts.auth&&!this.token)throw new ApiError(401,'LOGIN_REQUIRED','로그인이 필요합니다.');
    if(opts.workspace&&(!opts.auth||!this.workspaceId))throw new ApiError(403,'WORKSPACE_REQUIRED','작업실 정보를 확인해 주세요.');
    const epoch=this.epoch, sentToken=this.token;
    const headers=new Headers({Accept:opts.stream?'text/event-stream, application/json':'application/json'});if(opts.body!==undefined)headers.set('Content-Type','application/json');
    if(opts.auth&&sentToken)headers.set('Authorization',`Bearer ${sentToken}`);if(opts.workspace&&this.workspaceId)headers.set('X-Workspace-Id',this.workspaceId);
    if(opts.idempotencyKey)headers.set('Idempotency-Key',opts.idempotencyKey);if(opts.etag)headers.set('If-Match',opts.etag);if(opts.lastEventId)headers.set('Last-Event-ID',opts.lastEventId);
    const authCookie=url.pathname.startsWith('/api/v1/auth/');const method=opts.method??'GET';
    const signal=opts.auth?(opts.signal?AbortSignal.any([opts.signal,this.sessionController.signal]):this.sessionController.signal):opts.signal;
    {
      const res=await this.transport(url.href,{method,headers,redirect:opts.auth||authCookie||method!=='GET'?'error':'follow',body:opts.body===undefined?undefined:JSON.stringify(opts.body),credentials:authCookie?'include':'omit',cache:opts.auth||authCookie||opts.stream?'no-store':'no-cache',signal});
      signal?.throwIfAborted();
      if(opts.auth&&epoch!==this.epoch)throw new Error('종료된 세션');
      if(res.ok)return res;
      let code='HTTP_ERROR';let message=`요청 실패 (${res.status})`;try{const error=object(await res.json());code=typeof error.reasonCode==='string'?error.reasonCode:typeof error.code==='string'?error.code:code;if(typeof error.title==='string')message=error.title;}catch{/* 계약에 없는 응답은 일반 오류로 처리 */}
      signal?.throwIfAborted();
      if(opts.auth&&epoch!==this.epoch)throw new Error('종료된 세션');
      // 안전한 조회만 자동 재요청한다. 생성·결제는 명시적인 멱등 복구 흐름에서 처리한다.
      if(allowRefresh&&opts.auth&&res.status===401&&code==='TOKEN_EXPIRED'&&method==='GET'){
        if(sentToken===this.token)await this.refresh();if(epoch!==this.epoch||opts.signal?.aborted)throw new Error('종료된 요청');return this.send(path,opts,false);
      }
      // 만료된 변경 요청은 토큰만 갱신한다. 본문 재전송은 사용자 복구 동작에 맡긴다.
      if(allowRefresh&&opts.refreshOnExpired&&opts.auth&&res.status===401&&code==='TOKEN_EXPIRED'&&method!=='GET'){if(sentToken===this.token)await this.refresh();throw new ApiError(res.status,code,message,res.headers.get('Retry-After'));}
      if(!signal?.aborted&&res.status===403&&code==='SOURCE_RESTRICTED')this.notifySourceRestriction();
      if(opts.auth&&(res.status===401||(res.status===403&&code==='ACCOUNT_BLOCKED')))this.clearSession();
      throw new ApiError(res.status,code,message,res.headers.get('Retry-After'));
    }
  }
  async json(path:string,opts:RequestOptions={}):Promise<unknown>{const epoch=this.epoch;const response=await this.send(path,opts);const value:unknown=response.status===204||response.status===202&&response.headers.get('Content-Length')==='0'?null:await response.text().then(raw=>raw.length?JSON.parse(raw):null);opts.signal?.throwIfAborted();if(opts.auth&&epoch!==this.epoch)throw new Error('종료된 요청');if(!opts.signal?.aborted&&path!=='/trends/current'&&value!==null&&typeof value==='object'&&'restricted' in value&&value.restricted===true)this.notifySourceRestriction();return value;}
  async logout(){if(this.logoutPending)return;this.logoutPending=true;const refreshing=this.refreshPromise;this.clearSession();try{await refreshing?.catch(()=>{});await this.send('/auth/logout',{method:'POST'},false);}finally{this.logoutPending=false;}}
}
