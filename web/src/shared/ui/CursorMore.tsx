import { Button } from './Button';
import {AsyncState} from './AsyncState';
export function CursorMore({hasMore,busy,error,onMore}:{hasMore:boolean;busy:boolean;error:{message:string;until:number}|null;onMore:()=>void}){return error?<AsyncState error={error.message} retryAt={error.until} onRetry={onMore}/>:hasMore?<div className="page-more"><Button disabled={busy} onClick={onMore}>{busy?'불러오는 중…':'더 보기'}</Button></div>:null;}
