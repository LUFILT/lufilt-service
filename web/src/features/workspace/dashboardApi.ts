import { list, numberOrNull, object, text } from '../../shared/api/client';
import { item, type TrendItem } from '../trend/api';
import { parseProjectSummary, type ProjectSummary } from '../projects/projectSummary';

export interface DashboardWatchRow { topic: TrendItem; removed: boolean }
export interface DashboardWatch {
    items: DashboardWatchRow[]; roundAt: string; restricted: boolean;
    total: number | null; rising: number | null; emerging: number | null;
}
export interface DashboardHistoryRow { topicId: string; name: string; roundAt: string; fromState: string | null; toState: string | null }
export interface DashboardHistory { items: DashboardHistoryRow[]; restricted: boolean; week: number | null; total: number | null }
export interface DashboardProjects { items: ProjectSummary[]; active: number | null; review: number | null }
const optionalObject = (value: unknown) => value == null ? {} : object(value);
const optionalText = (value: unknown) => value == null ? null : text(value);
export function parseDashboardWatch(value: unknown): DashboardWatch {
    const raw = object(value), restricted = raw.restricted === true;
    const summary = optionalObject(raw.summary), states = optionalObject(summary.byState);
    return {
        roundAt: text(raw.roundAt), restricted,
        items: list(raw.items).map(entry => { const row = object(entry); return { topic: item(row.topic, restricted), removed: row.removed === true }; }),
        total: numberOrNull(summary.total), rising: restricted ? null : numberOrNull(states.RISING), emerging: restricted ? null : numberOrNull(states.EMERGING),
    };
}
export function parseDashboardHistory(value: unknown): DashboardHistory {
    const raw = object(value), restricted = raw.restricted === true, counts = optionalObject(raw.counts);
    return {
        restricted, week: restricted ? null : numberOrNull(counts.d7), total: restricted ? null : numberOrNull(counts.all),
        items: restricted ? [] : list(raw.items).map(entry => { const row = object(entry); return { topicId: text(row.topicId), name: text(row.name), roundAt: text(row.roundAt), fromState: optionalText(row.fromState), toState: optionalText(row.toState) }; }),
    };
}
export function parseDashboardProjects(value: unknown): DashboardProjects {
    const raw = object(value), counts = optionalObject(raw.counts);
    return { items: list(raw.items).map(parseProjectSummary), active: numberOrNull(counts.IN_PROGRESS), review: numberOrNull(counts.REVIEW) };
}
