import { list, object, text } from '../../shared/api/client';
import { optionalText } from '../../shared/api/responseFields';

export interface Member { userId: string; displayName: string; email: string | null; loginMethods: string[] }
export function parseMember(value: unknown): Member {
    const raw = object(value);
    return { userId: text(raw.userId), displayName: text(raw.displayName), email: optionalText(raw.email), loginMethods: list(raw.loginMethods).map(text) };
}
export function parseWorkspaceId(value: unknown): string {
    return text(object(object(value).workspace).workspaceId);
}
export function parseDisplayName(value: unknown) {
    const raw = object(value);
    return { userId: text(raw.userId), displayName: text(raw.displayName) };
}
