import type {ReactNode} from 'react';
/** Non-interactive placeholders preserve the layout without showing another query's data. */
export function SkeletonLines({rows=3}:{rows?:number}){return <div className="skeleton-lines" aria-hidden="true">{Array.from({length:rows},(_,i)=><div className="skeleton-line" key={i}/>)}</div>;}
export function Skeleton({children}:{children?:ReactNode}){return <div className="query-skeleton" role="status" aria-busy="true"><span className="sr">데이터를 불러오는 중입니다.</span><div aria-hidden="true">{children??<SkeletonLines/>}</div></div>;}
