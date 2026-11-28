import { list, numberOrNull, object, text } from './client';

/** 외부 응답은 경계에서 검증한다. 누락과 잘못된 타입을 구분한다. */
export const optionalText = (value: unknown): string | null => value == null ? null : text(value);
export const optionalObject = (value: unknown): Record<string, unknown> => value == null ? {} : object(value);
export function countOrNull(value: unknown): number | null {
    const count = numberOrNull(value);
    if (count !== null && (!Number.isSafeInteger(count) || count < 0)) throw new Error('건수 필드 형식 오류');
    return count;
}
export const optionalList = (value: unknown): unknown[] => value == null ? [] : list(value);
