import { Input, Select } from '../../../shared/ui/FormControl';
import { Button } from '../../../shared/ui/Button';
import { CheckoutPreviewDialog } from './BillingPreviewDialogs';
import { useEffect, useState } from 'react';
import { ApiClient, query } from '../../../shared/api/client';
import { WorkspaceHeading } from '../../../shared/ui/WorkspaceShell';
import { ResourcePanel } from '../../../shared/ui/ResourcePanel';
import { CursorMore } from '../../../shared/ui/CursorMore';
import { useWallet, useBillingProducts, useOrders, useUsage } from '../hooks';
import { featureCost, type Wallet, type BillingProducts } from '../billingDto';
const statusNames: Record<string, string> = { SUCCEEDED: '생성 완료', FAILED: '실패', CANCELLED: '취소', RESERVED: '예약 중', STREAMING: '생성 중', EXPIRED: '만료', GRANT: '지급', REFUND: '환불', ADJUST: '조정', EXPIRE: '만료' };
function creditDate(v: unknown) { const d = new Date(String(v ?? '')); if (!Number.isFinite(d.getTime()))
    return '—'; const f = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' }); return f.format(d).replace(/-/g, '.'); }

export function CreditsPage({ client, scope }: {
    client: ApiClient;
    scope: number;
}) {
    const [checkout, setCheckout] = useState(false);
    const wallet = useWallet(client, scope), products = useBillingProducts(client);
    const [q, setQ] = useState(''), [input, setInput] = useState(''), [month, setMonth] = useState(''), [type, setType] = useState('');
    const usage = useUsage(client, scope, '/billing/usage' + query({ q, month, type, limit: 20 }));
    const orders = useOrders(client, scope);
    // 조회 월은 서버 제공 선택지를 사용한다. 로딩 중 현재 선택값을 유지한다.
    const [monthOptions, setMonthOptions] = useState<{ scope: number; values: string[] }>({ scope, values: [] });
    const receivedMonths = usage.data?.meta.months;
    useEffect(() => { if (receivedMonths) setMonthOptions({ scope, values: receivedMonths }); }, [scope, receivedMonths]);
    const months = Array.from(new Set([...(receivedMonths ?? (monthOptions.scope === scope ? monthOptions.values : [])), ...(month ? [month] : [])])).sort().reverse();
    useEffect(() => { const t = window.setTimeout(() => setQ(input.trim()), 250); return () => window.clearTimeout(t); }, [input]);
    return <div className="credit24"><WorkspaceHeading title="크레딧" description="사용 가능한 크레딧과 이용 내역을 확인합니다."/><ResourcePanel resource={wallet}>{v => <CreditBalance wallet={v} products={products.data} onCheckout={() => setCheckout(true)}/>}</ResourcePanel><section className="usage24"><div className="usage-header24"><div><h2>이용 내역</h2><p>전략 후보·대본 생성과 크레딧 지급 기록을 확인합니다.</p></div></div><form className="credit-controls24" onSubmit={e => { e.preventDefault(); setQ(input.trim()); }}><Input placeholder="프로젝트 또는 이용 내역 검색" aria-label="이용 내역 검색" value={input} onChange={e => setInput(e.target.value)}/><Select appearance="compact" aria-label="조회 월" value={month} onChange={e => setMonth(e.target.value)}><option value="">전체 기간</option>{months.map(m => <option key={m} value={m}>{m.replace('-', '년 ')}월</option>)}</Select><Select appearance="compact" aria-label="이용 유형" value={type} onChange={e => setType(e.target.value)}>{[['', '전체 유형'], ['USE', '사용'], ['GRANT', '지급'], ['PENDING', '예약 중'], ['RETURNED', '반환·만료']].map(([k, l]) => <option key={k} value={k}>{l}</option>)}</Select></form><ResourcePanel resource={usage} stable="list">{data => data.items.length ? <div className="credit-log24">{data.items.map(v => <details key={String(v.groupId)}><summary><time className="credit-date24">{creditDate(v.occurredAt)}</time><span className="credit-desc24"><span className="credit-label24">{String(v.topicName ?? v.project.title ?? statusNames[String(v.kind)] ?? v.kind)}{v.feature === 'CONTENT_IDEA' ? ' · 전략 후보' : v.feature === 'SCRIPT' ? ' · 대본' : ''}</span><small>{statusNames[String(v.requestStatus ?? v.kind)] ?? String(v.requestStatus ?? v.kind ?? '')}</small></span><strong className="credit-delta24">{typeof v.creditsDelta === 'number' && v.creditsDelta > 0 ? '+' : ''}{String(v.creditsDelta ?? '—')}</strong><span className="credit-balance24"><small>잔액</small>{String(v.balanceAfter ?? '—')}</span><span className="credit-chevron24" aria-hidden="true">⌄</span></summary><div className="credit-expanded24"><p className="small muted">요청 ID: {String(v.requestId ?? '—')} · 잔액 {String(v.balanceAfter ?? '—')}</p>{v.entries.map(e => { return <div className="phase5-ledger-row" key={String(e.entryId)}><span>{String(e.entryType)}</span><span>잔액 {String(e.balanceDelta)} · 예약 {String(e.reservedDelta)} · 이후 잔액 {String(e.balanceAfter)}</span></div>; })}</div></details>)}</div> : <div className="empty">이용 내역이 없습니다.</div>}</ResourcePanel><CursorMore hasMore={!!usage.data?.nextCursor} busy={usage.busy} error={usage.pageError} onMore={usage.more}/></section><section className="usage24"><h2>결제 내역</h2><ResourcePanel resource={orders} stable="list">{data => data.items.length ? data.items.map(v => <article className="project-inline" key={String(v.orderId)}><div><b>{String(v.productName)}</b><small>{String(v.amountKrw)}원 · {String(v.status)}</small><p className="small muted">환불 가능 {String(v.refundable.amountKrw ?? '—')}원</p></div></article>) : <div className="empty">결제 내역이 없습니다.</div>}</ResourcePanel><CursorMore hasMore={!!orders.data?.nextCursor} busy={orders.busy} error={orders.pageError} onMore={orders.more}/></section><details className="credit-rules24"><summary>크레딧 사용 및 차감 기준</summary><ResourcePanel resource={products}>{data => <><p>매월 무료 지급 {String(data.freeMonthlyCredits ?? '—')}크레딧</p>{data.featurePrices.map(v => { return <div className="phase5-ledger-row" key={String(v.featureCode)}><b>{v.featureCode === 'CONTENT_IDEA' ? '전략 후보' : v.featureCode === 'SCRIPT' ? '대본' : String(v.featureCode)}</b><span>{String(v.credits)}크레딧 · 완료 개수별 차감 {v.chargeTable.map(String).join(' / ')}</span></div>; })}</>}</ResourcePanel></details><p className="credit-notice24">결제 및 환불 요청은 아직 연결하지 않았습니다.</p>{checkout && <CheckoutPreviewDialog client={client} onClose={() => setCheckout(false)}/>}</div>;
}

function CreditBalance({ wallet: v, products, onCheckout }: { wallet: Wallet; products?: BillingProducts; onCheckout: () => void }) {
    const { thisMonth: { granted, used }, nextGrant: next, expiring } = v;
    const idea = featureCost(products, 'CONTENT_IDEA'), script = featureCost(products, 'SCRIPT');
    const caption = v.available !== null && idea !== null && idea > 0 && script !== null && script > 0
        ? `전략 후보 ${Math.floor(v.available / idea)}회 또는 대본 ${Math.floor(v.available / script)}회`
        : '전략 후보·대본 생성에 사용합니다.';
    return <section className="balance24"><div className="balance-main24"><span className="credit-eyebrow">사용 가능한 크레딧</span><div className="balance-value24 num">{String(v.available ?? '—')}<small>크레딧</small></div><p className="balance-caption24">{caption}</p><Button variant="primary" className="buy-btn39" onClick={() => onCheckout()}>크레딧 충전</Button>{granted !== null && granted > 0 && used !== null && <><p className="credit-meter-label small muted">이번 달 지급 대비 사용량</p><div className="credit-usage-meter" role="img" aria-label={`이번 달 지급 ${granted}, 사용 ${used}`}><span style={{ width: `${Math.max(0, Math.min(used / granted, 1)) * 100}%` }}/></div><div className="balance-scale24"><span>이번 달 지급 {granted}</span><span>사용 {used}</span></div></>}{(granted === null || granted <= 0 || used === null) && <p className="credit-notice24">이번 달 지급·사용 기록이 없습니다.</p>}</div><div className="balance-side24"><div><span className="credit-eyebrow">예약 중</span><strong>{String(v.reserved ?? '—')}크레딧</strong><p>전체 잔액 {String(v.balance ?? '—')}</p></div><div><span className="credit-eyebrow">다음 무료 지급 예정</span><strong>+{String(next.credits ?? '—')}크레딧</strong><p>{String(next.at ?? '').slice(0, 10)} · 소멸 예정 {String(expiring.credits ?? '—')}크레딧</p></div></div></section>;
}
