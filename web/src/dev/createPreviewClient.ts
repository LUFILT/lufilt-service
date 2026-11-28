import categoryFixture from './category-fixture.json';
import {ApiClient,type ApiTransport} from '../shared/api/client';
import topics from './topics.json';
import strategy from './strategy.json';

// 합성 데이터 전용 transport. 네트워크로 폴백하지 않으며 실제 계정/결제/생성을 처리하지 않는다.
const ORIGIN='https://preview.example.invalid';
const TOKEN='local-preview-only';
const ROUND='2026-11-26T14:30:00+09:00';
const meta={roundAt:ROUND,publishedAt:'2026-11-26T14:38:00+09:00',platformStatus:{YOUTUBE:'OK',INSTAGRAM:'DISABLED',NAVER:'OK'},degraded:false,transitionsHeld:false,restricted:false};
const categories:Record<string,string>={howto:'26',people:'22',game:'20',music:'10',ent:'24',sports:'17',tech:'28'};
const surge:Record<string,readonly [number,number]>={balance:[3.2,18400],idlerpg:[2.8,15200],runcrew:[2.4,9800],jelly:[2.6,7600],matcha:[2.1,6100],ondevice:[3.5,5200],pdrn:[2.2,4300],lamp:[2,3500],suede:[2.3,2900],layer:[2.1,2400],decaf:[2.9,1800],citypop:[2,1200]};
const uuid=(n:number)=>`00000000-0000-4000-8000-${String(n).padStart(12,'0')}`;
const projectId=uuid(100),workspaceId=uuid(101),userId=uuid(102);
const source=topics.map((t,i)=>({...t,topicId:uuid(i+1),category:categories[t.sector]??'OTHER'}));
// 합성 추이: 기간 총합을 일별로 분배한다. 운영 수치 또는 실제 콘텐츠 ID가 아니다.
function previewSeries(t:typeof source[number],period:string){const n=period==='30d'?30:7;const m=t.m[n===30?'30':'7'];const days=Array.from({length:n},(_,i)=>new Date(Date.parse('2026-11-26T00:00:00Z')-(n-1-i)*86400000).toISOString().slice(0,10));
 const weights=days.map((d,i)=>d<t.first?0:1+i/n);const sum=weights.reduce((a,b)=>a+b,0)||1;let acc=0,old=0,oldAds=0;const totalAds=m.ad>=0&&m.ad<100?Math.round(m.count*m.ad/(100-m.ad)):0;const yt=weights.map(w=>{acc+=w;const next=Math.round(acc/sum*m.count);const ads=Math.round(acc/sum*totalAds);const v=next-old,a=ads-oldAds;old=next;oldAds=ads;return {n:v,a,u:0};});
 return {days,series:{YOUTUBE:yt,NAVER:[]},summary:{YOUTUBE:{count:m.count,prevCount:n===30?null:m.prevCount,growthPct:n===30||!m.prevCount?null:(m.count-m.prevCount)/m.prevCount*100}}};}
function topicItem(t:typeof source[number],period:string){
 const m=period==='1d'?t.m['1']:t.m['7'];
 return {topicId:t.topicId,name:t.name,category:t.category,state:t.state,firstSeenAt:t.first+'T00:00:00+09:00',description:null,score:m.idx,forecastScore:t.forecast,forecastDelta:null,sampleCount:m.count,prevCount:m.prevCount,increase:m.count-m.prevCount,growthPct:m.prevCount>0?(m.count-m.prevCount)/m.prevCount*100:null,adRatio:m.ad/100,unknownRatio:null,channels7d:t.m['7'].ch,trendType:null,isNew:t.state==='EMERGING',isSurge:!!surge[t.id],daily:previewSeries(t,'7d').series.YOUTUBE.map(x=>x.n),covers:previewEvidence(t).filter(v=>v.adLabel==='N').map(v=>({platform:v.platform,externalId:v.externalId,title:v.title}))};
}
const topic=topicItem(source[0],'7d');
const projectSummary={projectId,title:'11월 립 메이크업',topic:{topicId:topic.topicId,name:topic.name,category:topic.category,state:topic.state,firstSeenAt:topic.firstSeenAt},format:'SHORTS',status:'IN_PROGRESS',reviewNote:null,archived:false,referenceCount:1,versionCount:0,version:1,createdAt:ROUND,updatedAt:ROUND};
// UI 검증용 합성 영상. 외부 사이트를 호출하지 않고 화면에서만 확인한다.
function previewEvidence(t:typeof source[number]){
 const offset=source.indexOf(t)*4;
 return Array.from({length:4},(_,i)=>{
  const externalId=`pv${String(offset+i+1).padStart(9,'0')}`;
  return {platform:'YOUTUBE',externalId,url:`https://www.youtube.com/watch?v=${externalId}`,
   title:`[시연] ${t.name} 참고 콘텐츠 ${i+1}`,channelTitle:'시연 채널',
   publishedAt:`2026-11-${26-i}T10:00:00+09:00`,adLabel:i===2?'A':i===3?'U':'N',
   availability:i===2?'NOT_EMBEDDABLE':i===3?'UNAVAILABLE':'AVAILABLE',mediaType:null,likeCount:null,commentCount:null};
 });
}
const previewReference={...previewEvidence(source[0])[0],referenceId:uuid(107),project:{projectId,title:projectSummary.title},expired:false,createdAt:ROUND};
const ideaId=uuid(103);
const candidates=[{no:1,angle:'REVIEW',title:'젤리 립 2주 사용 비교',hook:'광고 없이 직접 비교했습니다',summary:'광고 표시 없는 후기에서 반복된 장단점을 같은 조건으로 비교',approach:'같은 조건으로 비교',kpi:'저장률',hashtags:[],evidenceIds:[]},{no:2,angle:'HOWTO',title:'젤리 립 따라 하기 3단계',hook:'처음이라면 이 순서대로만',summary:'사용 순서와 주의점을 짧게 보여 줌',approach:'순서 설명',kpi:'저장률',hashtags:[],evidenceIds:[]},{no:3,angle:'EXPERIMENT',title:'젤리 립 7일 실험 기록',hook:'일주일 뒤 결과가 의외였습니다',summary:'조건을 맞춰 전후를 기록',approach:'전후 기록',kpi:'완주율',hashtags:[],evidenceIds:[]}];
const idea={requestId:ideaId,feature:'CONTENT_IDEA',status:'SUCCEEDED',projectId,topicId:topic.topicId,parentRequestId:null,candidateNo:null,regeneratedFrom:null,reservedCredits:2,chargedCredits:2,completedCount:3,feedback:null,createdAt:ROUND,settledAt:ROUND};
const project={...projectSummary,draft:{tone:'REVIEW',lengthSec:30,useChannelProfile:false,brief:{channel:'YouTube Shorts',audience:'립 메이크업 관심층',goal:'젤리 립의 광택과 지속력 비교'},selected:{ideaRequestId:ideaId,candidateNo:1},strategy,checks:[false,false,false,false]}};
function response(value:unknown,status=200,extra:Record<string,string>={}){return new Response(value===null?null:JSON.stringify(value),{status,headers:{'Content-Type':'application/json',...extra}});}
function error(status:number,code:string,title:string){return response({status,code,title},status);}
function page<T>(items:T[],p:URLSearchParams,extra:Record<string,unknown>={}){
 const limit=Math.min(50,Math.max(1,Number(p.get('limit'))||20));
 // 시연 커서도 조회 조건에 묶는다. 운영 커서의 서명 알고리즘은 백엔드 책임이다.
 const conditions=new URLSearchParams(p);conditions.delete('cursor');conditions.delete('limit');conditions.sort();
 const signature=encodeURIComponent(conditions.toString());
 const raw=p.get('cursor');const match=raw?.match(/^preview-(\d+):(.*)$/);if(raw&&(!match||match[2]!==signature))return error(400,'CURSOR_MISMATCH','잘못된 시연 커서');
 const start=match?Number(match[1]):0;const end=start+limit;
 return response({...extra,items:items.slice(start,end),nextCursor:end<items.length?`preview-${end}:${signature}`:null});
}
export function createPreviewClient(){
 let authenticated=false;
 const transport:ApiTransport=async(url,init)=>{
  init.signal?.throwIfAborted();
  const u=new URL(url),p=u.searchParams,method=init.method??'GET';
  if(u.origin!==ORIGIN||!u.pathname.startsWith('/api/v1/'))return error(400,'PREVIEW_ROUTE','시연 전용 경로가 아닙니다.');
  const path=u.pathname.slice('/api/v1'.length);
  if(path==='/auth/refresh'&&method==='POST')return authenticated?response({accessToken:TOKEN}):error(401,'TOKEN_EXPIRED','시연 로그인이 필요합니다.');
  if(path==='/auth/logout'&&method==='POST'){authenticated=false;return response(null,204);}
  if(method!=='GET')return error(403,'PREVIEW_READ_ONLY','시연 모드에서는 실제 변경 요청을 처리하지 않습니다.');
  if(path==='/categories')return response({items:categoryFixture});
  if(path==='/trends/current')return response(meta);
  if(path==='/topics/search')return response({items:source.filter(t=>(!p.get('category')||t.category===p.get('category'))&&t.name.toLowerCase().includes((p.get('q')??'').toLowerCase())).slice(0,10).map(t=>topicItem(t,'7d'))});
  if(path==='/public/forecasts')return page([],p,{summary:{evaluated:0,pending:0,hits:0,eligible:0},asOfDates:[]});
  if(path==='/trends'||path==='/trends/live'){
   if(p.has('roundAt')&&p.get('roundAt')!==ROUND)return error(410,'SNAPSHOT_EXPIRED','시연 회차가 만료되었습니다.');
   const pool=source.filter(t=>!p.get('category')||t.category===p.get('category'));
   if(path==='/trends/live')return page(pool.flatMap(t=>surge[t.id]?[{...topicItem(t,'7d'),surgeRatio:surge[t.id][0],surgeScore:surge[t.id][1]}]:[]).sort((a,b)=>b.surgeScore-a.surgeScore).map((t,i)=>({...t,rank:i+1})),p,meta);
   const rows=pool.filter(t=>(!p.get('state')||t.state===p.get('state'))&&t.name.toLowerCase().includes((p.get('q')??'').toLowerCase())&&(p.get('discovery')!=='true'||t.state==='EMERGING')).map(t=>topicItem(t,p.get('period')??'7d'));
   const sort=p.get('sort');const value=(t:typeof rows[number])=>sort==='growth'?t.growthPct:sort==='increase'?t.increase:sort==='videos'?t.sampleCount:sort==='adShare'?t.adRatio:sort==='first_seen'?Date.parse(t.firstSeenAt):t.forecastScore;
   rows.sort((a,b)=>(value(b)??-Infinity)-(value(a)??-Infinity)||a.topicId.localeCompare(b.topicId));
   return page(rows,p,{...meta,summary:{topicCount:rows.length,newCount:rows.filter(t=>t.isNew).length,risingCount:rows.filter(t=>t.state==='RISING').length}});
  }
  const match=path.match(/^\/topics\/([^/]+)(\/evidence|\/timeseries|\/related)?$/);
  if(match){const t=source.find(t=>t.topicId===match[1]);if(!t)return error(404,'NOT_FOUND','주제를 찾을 수 없습니다.');if(match[2]==='/evidence')return page(p.get('platform')==='INSTAGRAM'?[]:previewEvidence(t).filter(v=>(!p.get('adLabel')||v.adLabel===p.get('adLabel'))&&(!p.get('day')||v.publishedAt.slice(0,10)===p.get('day'))),p);if(match[2]==='/timeseries'){const data=previewSeries(t,p.get('period')??'7d');return response({...data,series:{YOUTUBE:data.series.YOUTUBE}});}if(match[2]==='/related')return response({items:source.filter(x=>x.category===t.category&&x.topicId!==t.topicId).slice(0,4).map(x=>topicItem(x,'7d'))});if(p.get('roundAt')!==ROUND)return error(410,'SNAPSHOT_EXPIRED','시연 회차가 만료되었습니다.');return response({...topicItem(t,'7d'),roundAt:ROUND,platforms:[{platform:'YOUTUBE',state:t.state,count:t.m['7'].count,prevCount:t.m['7'].prevCount,growthPct:t.m['7'].prevCount>0?(t.m['7'].count-t.m['7'].prevCount)/t.m['7'].prevCount*100:null,adRatio:t.m['7'].ad/100,unknownRatio:null,channels:t.m['7'].ch,comparable:t.m['7'].prevCount>0}],forecast:{asOfDate:'2026-11-26',score:t.forecast,scoreDelta:null,flag:'NONE',platforms:['YOUTUBE']},firstRisingAt:null});}
  if(path==='/billing/products')return response({products:[],freeMonthlyCredits:30,featurePrices:[{featureCode:'CONTENT_IDEA',credits:2,chargeTable:[0,1,1,2]},{featureCode:'SCRIPT',credits:3,chargeTable:[0,3]}]});
  if(!authenticated||new Headers(init.headers).get('Authorization')!==`Bearer ${TOKEN}`)return error(401,'LOGIN_REQUIRED','시연 로그인이 필요합니다.');
  if(path==='/me')return response({userId,email:'demo@local.invalid',displayName:'시연 회원',loginMethods:['EMAIL'],createdAt:ROUND,workspace:{workspaceId,name:'내 작업실',type:'PERSONAL',role:'OWNER'},plan:{code:'FREE',monthlyCredits:30},operatorRole:null});
  if(path==='/channel-profile')return response({category:null,audience:'',tone:'',sampleTitles:[],updatedAt:null});
  if(path==='/projects')return page((p.get('topicId')&&p.get('topicId')!==projectSummary.topic.topicId)||p.get('archived')==='true'||(p.get('status')&&!p.get('status')?.split(',').includes('IN_PROGRESS'))||(p.get('format')&&p.get('format')!==projectSummary.format)||(p.get('q')&&!`${projectSummary.title} ${topic.name}`.includes(p.get('q')??''))?[]:[projectSummary],p,{counts:{all:1,IN_PROGRESS:1,REVIEW:0,DONE:0,archived:0}});
  if(path===`/projects/${projectId}`)return response(project,200,{ETag:'"1"'});
  if(path===`/projects/${projectId}/references`)return response({items:[previewReference]});
  if(path===`/projects/${projectId}/versions`)return response({items:[]});
  if(path==='/ai/requests')return page(p.get('projectId')===projectId&&(!p.get('feature')||p.get('feature')==='CONTENT_IDEA')?[idea]:[],p);
  if(path===`/ai/requests/${ideaId}`)return response({...idea,result:{candidates}});
  if(path==='/watchlist/ids')return response({topicIds:source.slice(0,3).map(t=>t.topicId)});
  if(path==='/watchlist'){
   const rows=source.slice(0,3).filter(t=>(!p.get('q')||t.name.includes(p.get('q')??''))&&(!p.get('category')||t.category===p.get('category'))&&(!p.get('state')||t.state===p.get('state'))).map(t=>({topic:topicItem(t,'7d'),alertMode:'OFF',savedAt:ROUND,lastChangeAt:null,removed:false}));
   const sort=p.get('sort');const score=(t:typeof rows[number]['topic'])=>sort==='growth'?t.growthPct:sort==='increase'?t.increase:sort==='videos'?t.sampleCount:sort==='saved'||sort==='recent_change'?null:t.forecastScore;
   if(sort!=='saved'&&sort!=='recent_change')rows.sort((a,b)=>(score(b.topic)??-Infinity)-(score(a.topic)??-Infinity)||a.topic.topicId.localeCompare(b.topic.topicId));
   return page(rows,p,{...meta,summary:{total:3,byState:{RISING:2,EMERGING:1,PEAK:0,DECLINING:0,DORMANT:0}}});
  }
  if(path==='/billing/usage')return page([{groupId:uuid(104),kind:'REQUEST',feature:'CONTENT_IDEA',requestId:ideaId,requestStatus:'SUCCEEDED',project:{projectId,title:projectSummary.title},topicName:topic.name,creditsDelta:-2,reservedDelta:0,balanceAfter:28,occurredAt:ROUND,entries:[{entryId:uuid(105),entryType:'RESERVE',balanceDelta:0,reservedDelta:2,balanceAfter:30,createdAt:ROUND},{entryId:uuid(106),entryType:'CAPTURE',balanceDelta:-2,reservedDelta:-2,balanceAfter:28,createdAt:ROUND}]}],p,{months:['2026-11']});
  if(path==='/watchlist/history')return page([],p,{counts:{d7:0,d30:0,all:0}});
  if(path==='/references')return page([previewReference],p);
  if(path==='/notifications')return response({items:[],nextCursor:null,unreadCount:0});
  if(path==='/billing/orders')return page([],p);
  if(path==='/billing/wallet')return response({balance:28,reserved:0,available:28,plan:{code:'FREE',monthlyCredits:30},thisMonth:{granted:30,used:2},nextGrant:{at:'2026-12-01T00:00:00+09:00',credits:30},expiring:{at:'2026-12-01T00:00:00+09:00',credits:28}});
  return error(501,'PREVIEW_UNSUPPORTED','시연 응답이 준비되지 않은 API입니다.');
 };
 const client=new ApiClient(ORIGIN,transport);
 return {client,login:()=>{client.setSession(TOKEN,workspaceId);authenticated=true;}};
}
