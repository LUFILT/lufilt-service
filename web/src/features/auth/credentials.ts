/** 가입 및 재설정 규칙: 8~64자, 영문과 숫자 포함. 로그인에는 새 비밀번호 규칙을 강제하지 않는다. */
export function validEmail(value: string): boolean {
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value.trim());
}
export function passwordRules(value: string) {
    const length = Array.from(value).length;
    return { length: length >= 8 && length <= 64, letter: /[A-Za-z]/.test(value), digit: /[0-9]/.test(value) };
}
export function validPassword(value: string): boolean {
    return Object.values(passwordRules(value)).every(Boolean);
}
export type MailLinkKind = 'signup' | 'reset';
/** 이메일 링크는 fragment에서만 읽고, 자동으로 소비하지 않는다. */
export function readMailLink(path: string, hash: string): { kind: MailLinkKind; token: string } | null {
    const normalized = path.replace(/\/$/, '');
    const token = new URLSearchParams(hash.slice(1)).get('token') ?? '';
    if (normalized === '/auth/password-reset' || normalized === '/auth/password-reset/confirm') return { kind: 'reset', token };
    if (normalized === '/auth/signup/verify' || token) return { kind: 'signup', token };
    return null;
}
