import { list, object, text } from '../../shared/api/client';
import { countOrNull, optionalObject, optionalText } from '../../shared/api/responseFields';
export interface ProjectTopic { id:string; name:string; category:string }

export interface ProjectSummary {
    projectId: string;
    title: string;
    format: string;
    status: string;
    topic?: ProjectTopic;
    updatedAt: string;
    referenceCount: number | null;
    versionCount: number | null;
}
export function parseProjectSummary(value: unknown): ProjectSummary {
    const row = object(value);
    const topic = row.topic == null ? undefined : object(row.topic);
    return {
        projectId: text(row.projectId), title: text(row.title), format: text(row.format), status: text(row.status),
        updatedAt: text(row.updatedAt),
        referenceCount: countOrNull(row.referenceCount), versionCount: countOrNull(row.versionCount),
        topic: topic ? { id: text(topic.topicId), name: text(topic.name), category: text(topic.category) } : undefined,
    };
}
export function parseProjectSummaries(value: unknown): ProjectSummary[] {
    return list(object(value).items).map(parseProjectSummary);
}

export const projectStatuses = ['', 'IN_PROGRESS', 'REVIEW', 'DONE', 'archived'] as const;
export type ProjectStatusFilter = typeof projectStatuses[number];
export function parseProjectPage(value: unknown) {
    const raw = object(value), counts = optionalObject(raw.counts);
    return { items: list(raw.items).map(parseProjectSummary), nextCursor: optionalText(raw.nextCursor),
        meta: { counts: { all: countOrNull(counts.all), IN_PROGRESS: countOrNull(counts.IN_PROGRESS), REVIEW: countOrNull(counts.REVIEW), DONE: countOrNull(counts.DONE), archived: countOrNull(counts.archived) } } };
}
export const projectIdentity = (value: ProjectSummary) => value.projectId;
