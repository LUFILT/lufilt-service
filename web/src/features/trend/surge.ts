import {list,numberOrNull,object,text} from '../../shared/api/client';
export interface SurgeRow {id:string;name:string;category:string;rank:number;ratio:number;score:number}
// 서버 순위를 유지한다. 배수는 직전 3시간 대비이며 정렬 점수가 아니다.
export function parseSurgeRows(value:unknown):SurgeRow[]{return list(value).map(raw=>{const v=object(raw);const rank=numberOrNull(v.rank),ratio=numberOrNull(v.surgeRatio),score=numberOrNull(v.surgeScore);if(rank===null||!Number.isInteger(rank)||rank<1||ratio===null||ratio<2||score===null||score<0)throw new Error('급상승 응답 계약 오류');return {id:text(v.topicId),name:text(v.name),category:text(v.category),rank,ratio,score};});}
export const formatSurgeRatio=(ratio:number)=>`${ratio.toFixed(1)}배`;
