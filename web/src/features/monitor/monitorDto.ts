import { list, object, text } from '../../shared/api/client';
import { countOrNull, optionalObject, optionalText } from '../../shared/api/responseFields';
import { item, type TrendItem } from '../trend/api';
import type { AlertMode } from './api';
import type { CursorPage } from '../../shared/hooks/cursorPage';

export interface WatchRow { topic: TrendItem; alertMode: AlertMode; removed: boolean; lastChangeAt: string | null }
export interface WatchMeta { roundAt: string; restricted: boolean; total: number | null }
export interface HistoryRow { topicId: string; name: string; roundAt: string; fromState: string | null; toState: string | null }
export interface HistoryMeta { restricted: boolean; week: number | null }

export function parseWatchPage(value: unknown): CursorPage<WatchRow, WatchMeta> {
    const raw = object(value), restricted = raw.restricted === true;
    return {
        items: list(raw.items).map(entry => {
            const row = object(entry);
            if (row.alertMode !== 'INSTANT' && row.alertMode !== 'OFF') throw new Error('알림 방식 응답 오류');
            return { topic: item(row.topic, restricted), alertMode: row.alertMode, removed: row.removed === true,
                lastChangeAt: restricted ? null : optionalText(row.lastChangeAt) };
        }),
        nextCursor: optionalText(raw.nextCursor),
        meta: { roundAt: text(raw.roundAt), restricted, total: countOrNull(optionalObject(raw.summary).total) },
    };
}
export function parseHistoryPage(value: unknown): CursorPage<HistoryRow, HistoryMeta> {
    const raw = object(value), restricted = raw.restricted === true;
    return {
        items: restricted ? [] : list(raw.items).map(entry => {
            const row = object(entry);
            return { topicId: text(row.topicId), name: text(row.name), roundAt: text(row.roundAt), fromState: optionalText(row.fromState), toState: optionalText(row.toState) };
        }),
        nextCursor: restricted ? null : optionalText(raw.nextCursor),
        meta: { restricted, week: restricted ? null : countOrNull(optionalObject(raw.counts).d7) },
    };
}
export const watchIdentity = (row: WatchRow) => row.topic.topicId;
export const historyIdentity = (row: HistoryRow) => `${row.topicId}:${row.roundAt}`;
export const compatibleWatch = (a: WatchMeta, b: WatchMeta) => a.roundAt === b.roundAt && a.restricted === b.restricted;
export const compatibleHistory = (a: HistoryMeta, b: HistoryMeta) => a.restricted === b.restricted;
