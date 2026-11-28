import {format} from './TrendVisuals';

type RankingTotals = {topicCount:number|null;newCount:number|null;risingCount:number|null};

/** 숫자와 단위를 분리하여 같은 지표 열의 끝 위치를 맞춘다. */
export function MetricValue({value,unit}:{value:number|null|undefined;unit:string}) {
    const text = value == null ? '—' : format(value);
    return <span className={`trend-metric-value num${text.length>=7?' is-long':''}`}><span className="trend-metric-number">{text}</span><span className="trend-metric-unit" aria-hidden={value==null}>{value==null?'':unit}</span></span>;
}

/** 메인과 분야 탐색이 동일한 집계 슬롯을 사용한다. 조회 중에는 0 대신 —를 표시한다. */
export function RankingSummary({summary}:{summary?:RankingTotals}) {
    const metrics = [
        {label:'전체 키워드',value:summary?.topicCount,kind:'observed'},
        {label:'신규',value:summary?.newCount,kind:'new'},
        {label:'상승',value:summary?.risingCount,kind:'rising'},
    ];
    return <dl className="ranking-summary" aria-label="현재 조회 조건 전체 집계">
        {metrics.map(({label,value,kind})=><div key={kind} className={`ranking-summary-item is-${kind}`}>
            <dt>{label}</dt><dd><MetricValue value={value} unit="개"/></dd>
        </div>)}
    </dl>;
}
