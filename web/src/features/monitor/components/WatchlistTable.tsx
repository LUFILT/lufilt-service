import { TrendStateBadge } from '../../trend/components/TrendStateBadge';
import { Button } from '../../../shared/ui/Button';
import { categories } from '../../trend/api';
import { CountBars, dateKst, format, natureLabel } from '../../trend/components/TrendVisuals';
import type { AlertMode } from '../api';
import type { WatchRow } from '../monitorDto';
import type { WatchControl } from '../hooks/useWatchlist';

export function WatchlistHeader() {
    return <div className="watch-head watch-grid" role="row">
        {['키워드', '상태', '광고 표시 없는 영상', '7일 추이', '알림'].map(label =>
            <span key={label} role="columnheader">{label}</span>)}
    </div>;
}

type WatchlistTableProps = {
    rows: WatchRow[];
    roundAt: string;
    restricted: boolean;
    watch: WatchControl;
    checked: string[];
    onChecked: (id: string, selected: boolean) => void;
    onOpen: (id: string, roundAt: string) => void;
    onForecast: (id: string) => void;
    onAlertMode: (id: string, name: string, mode: AlertMode) => void;
};

export function WatchlistTable({ rows, roundAt, restricted, watch, checked, onChecked, onOpen, onForecast, onAlertMode }: WatchlistTableProps) {
    if (!rows.length) return <div role="row"><div role="cell" aria-colspan={5} className="monitor-empty">관심 키워드가 없습니다.</div></div>;
    return <div role="rowgroup">{rows.map(row => {
        const topic = row.topic;
        const alertMode = row.alertMode;
        return <div role="row" className="watch-row watch-grid" key={topic.topicId}>
            <div className="watch-name23" role="cell">
                <input type="checkbox" aria-label={`${topic.name} 선택`} checked={checked.includes(topic.topicId)}
                    onChange={e => onChecked(topic.topicId, e.target.checked)}/>
                <div className="watch-keyword">
                    <button className="topic-name" disabled={row.removed === true} onClick={() => onOpen(topic.topicId, roundAt)}>{topic.name}</button>
                    <small>{categories[topic.category] ?? topic.category}{!restricted && ` · ${natureLabel(topic.trendType)}`}</small>
                    {!restricted && <div className="monitor29-forecast">
                        <Button variant="ghost" size="small" onClick={() => onForecast(topic.topicId)}>7일 전망 {format(topic.forecastScore, '점')} ↗</Button>
                        <small>전일 대비 {topic.forecastDelta == null ? '비교 불가' : format(topic.forecastDelta, '점')}</small>
                    </div>}
                </div>
            </div>
            <div role="cell" className="watch-metric"><span className="watch-mobile-label">상태</span>
                {restricted ? '—' : <TrendStateBadge state={topic.state}/>}
                {!restricted && typeof row.lastChangeAt === 'string' && <small>{dateKst(row.lastChangeAt)} 판정</small>}
            </div>
            <div role="cell" className="watch-metric"><span className="watch-mobile-label">광고 표시 없는 영상</span>
                <strong className="num">{format(restricted ? null : topic.sampleCount, '건')}</strong><small>직전 7일 대비 {format(restricted ? null : topic.growthPct, '%')}</small>
            </div>
            <div role="cell" className="watch-metric"><span className="watch-mobile-label">7일 추이</span><div className="watch-spark"><CountBars values={restricted ? [] : topic.daily}/></div></div>
            <div role="cell" className="watch-action"><span className="watch-mobile-label">알림</span>
                <Button variant="ghost" size="small" onClick={() => onAlertMode(topic.topicId, topic.name, alertMode)}>{alertMode === 'INSTANT' ? '즉시 알림' : '알림 끔'}</Button>
                <Button size="small" aria-label={`${topic.name} 관심 해제`} disabled={watch.readOnly || watch.busy || !watch.ready || !watch.ids.includes(topic.topicId)} onClick={() => {
                    if (window.confirm('관심 키워드를 해제할까요?')) watch.toggle(topic.topicId);
                }}>×</Button>
            </div>
        </div>;
    })}</div>;
}
