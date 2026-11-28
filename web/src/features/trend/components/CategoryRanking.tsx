import {MetricValue} from './TrendMetrics';
import { TrendStateBadge } from './TrendStateBadge';
import type { ReactNode } from 'react';
import { type TrendItem } from '../api';
import { CATEGORY_PREVIEW_LIMIT } from '../categoryOverview';
import { format, TrendRanking } from './TrendVisuals';

interface Props {
    catalog: import('../categoryCatalog').Category[];
    items: TrendItem[];
    period: '1d' | '7d';
    restricted: boolean;
    onOpen: (id: string) => void;
    onCategory: (category: string) => void;
    renderActions?: (item: TrendItem) => ReactNode;
}

function BriefingRow({item,index,period,onOpen,actions}:{item:TrendItem;index:number;period:Props['period'];onOpen:()=>void;actions?:ReactNode}) {
    const growth = item.growthPct;
    const change = growth === null ? '비교 불가' : `${growth > 0 ? '+' : ''}${format(growth,'%')}`;
    return <li className="category-ranking-row">
        <span className="category-ranking-rank num" aria-label={`${index+1}위`}>{String(index+1).padStart(2,'0')}</span>
        <div className="briefing-topic">
            <div className="category-ranking-status"><TrendStateBadge state={item.state}/></div>
            <button type="button" className="category-ranking-topic" onClick={onOpen}>{item.name}</button>
        </div>
        <dl className="briefing-metrics">
            <div className="briefing-volume"><dt>{period === '1d' ? '24시간' : '7일'} 콘텐츠</dt><dd className="num"><MetricValue value={item.sampleCount} unit="건"/></dd></div>
            <div className="briefing-growth"><dt>직전 {period === '1d' ? '24시간' : '7일'} 대비</dt><dd className="num">{change}</dd></div>
            <div className="briefing-forecast"><dt>7일 전망</dt><dd className="num"><MetricValue value={item.forecastScore} unit="점"/></dd></div>
        </dl>
        <div className="category-ranking-actions">{actions}</div>
    </li>;
}

/** 분야별 브리핑은 서버 순위를 유지한다. 데이터 개수로 분야 위치를 바꾸지 않는다. */
export function CategoryRanking(props: Props) {
    const { items, period, onOpen, onCategory, renderActions } = props;
    if (props.restricted) return <TrendRanking {...props}/>;
    // 하나의 행 우선 그리드를 사용해 결과 개수와 무관하게 분야 순서를 유지한다.
    const nav = props.catalog.filter(c => c.inNav);
    const groups = nav.map(c => ({
        id: c.categoryId,
        name: c.name,
        items: items.filter(item => item.category === c.categoryId).slice(0, CATEGORY_PREVIEW_LIMIT),
    }));
    if (!nav.length) return <div className="empty">표시할 분야가 없습니다.</div>;
    const renderGroup=(group:typeof groups[number])=><section className="category-ranking-card" key={group.id} aria-label={`${group.name} 주요 트렌드`}>
        <header className="category-ranking-heading"><h3>{group.name}</h3><button type="button" className="category-ranking-link" onClick={() => onCategory(group.id)} aria-label={`${group.name} 전체 보기`}>전체 보기 <span aria-hidden="true">↗</span></button></header>
        {group.items.length>0?<ol className="category-ranking-list">{group.items.map((item,index)=><BriefingRow key={item.topicId} item={item} index={index} period={period} onOpen={()=>onOpen(item.topicId)} actions={renderActions?.(item)}/>)}</ol>:<p className="category-ranking-empty">현재 조건에 맞는 트렌드가 없습니다.</p>}
    </section>;
    return <div className="category-ranking-grid" data-columns={2}>{groups.map(renderGroup)}</div>;
}
