import { list, numberOrNull, object, text } from '../../shared/api/client';
import { countOrNull, optionalObject, optionalText } from '../../shared/api/responseFields';

export function parseWallet(value: unknown) {
    const raw = object(value), month = optionalObject(raw.thisMonth), next = optionalObject(raw.nextGrant), expiring = optionalObject(raw.expiring);
    return { available: countOrNull(raw.available), balance: countOrNull(raw.balance), reserved: countOrNull(raw.reserved),
        thisMonth: { granted: countOrNull(month.granted), used: countOrNull(month.used) },
        nextGrant: { at: optionalText(next.at), credits: countOrNull(next.credits) },
        expiring: { at: optionalText(expiring.at), credits: countOrNull(expiring.credits) } };
}
export type Wallet = ReturnType<typeof parseWallet>;
export function parseProducts(value: unknown) {
    const raw = object(value);
    return { freeMonthlyCredits: countOrNull(raw.freeMonthlyCredits), products: list(raw.products).map(entry => {
        const row = object(entry);
        return { productId: text(row.productId), name: text(row.name), priceKrw: countOrNull(row.priceKrw), credits: countOrNull(row.credits) };
    }), featurePrices: list(raw.featurePrices).map(entry => {
        const row = object(entry);
        return { featureCode: text(row.featureCode), credits: countOrNull(row.credits), chargeTable: list(row.chargeTable).map(countOrNull) };
    }) };
}
export type BillingProducts = ReturnType<typeof parseProducts>;
export function parseOrder(value: unknown) {
    const row = object(value), refund = optionalObject(row.refundable);
    return { orderId: text(row.orderId), productName: text(row.productName), status: text(row.status), amountKrw: countOrNull(row.amountKrw),
        createdAt: text(row.createdAt), approvedAt: optionalText(row.approvedAt), refundable: { amountKrw: countOrNull(refund.amountKrw), credits: countOrNull(refund.credits) } };
}
export function parseOrders(value: unknown) {
    const raw = object(value);
    return { items: list(raw.items).map(parseOrder), nextCursor: optionalText(raw.nextCursor), meta: {} };
}
export type Order = ReturnType<typeof parseOrder>;
export const orderIdentity = (row: Order) => row.orderId;
function parseUsage(value: unknown) {
    const row = object(value), project = optionalObject(row.project);
    return { groupId: text(row.groupId), kind: text(row.kind), feature: optionalText(row.feature), requestId: optionalText(row.requestId),
        requestStatus: optionalText(row.requestStatus), topicName: optionalText(row.topicName), project: { title: optionalText(project.title) },
        creditsDelta: numberOrNull(row.creditsDelta), balanceAfter: countOrNull(row.balanceAfter), occurredAt: text(row.occurredAt),
        entries: list(row.entries).map(entry => { const e = object(entry); return { entryId: text(e.entryId), entryType: text(e.entryType), balanceDelta: numberOrNull(e.balanceDelta), reservedDelta: numberOrNull(e.reservedDelta), balanceAfter: countOrNull(e.balanceAfter) }; }) };
}
export function parseUsagePage(value: unknown) {
    const raw = object(value);
    const months = list(raw.months).map(text);
    if (months.some(month => !/^\d{4}-(0[1-9]|1[0-2])$/.test(month))) throw new Error('조회 월 응답 오류');
    return { items: list(raw.items).map(parseUsage), nextCursor: optionalText(raw.nextCursor), meta: { months } };
}
export type Usage = ReturnType<typeof parseUsage>;
export const usageIdentity = (row: Usage) => row.groupId;
export function featureCost(products: BillingProducts | undefined, feature: string): number | null {
    return products?.featurePrices.find(price => price.featureCode === feature)?.credits ?? null;
}
