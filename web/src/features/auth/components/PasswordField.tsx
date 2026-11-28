import { useId, useState } from 'react';
import { Input } from '../../../shared/ui/FormControl';
import { Button } from '../../../shared/ui/Button';
import { passwordRules } from '../credentials';

export function PasswordField({ label, value, onChange, disabled, newPassword = false, rules = false, mismatch = false }: {
    label: string; value: string; onChange: (value: string) => void; disabled: boolean;
    newPassword?: boolean; rules?: boolean; mismatch?: boolean;
}) {
    const id = useId();
    const [visible, setVisible] = useState(false);
    const checks = passwordRules(value);
    return <div className="auth-field">
        <label htmlFor={id}>{label}</label>
        <div className="auth-password-row">
            <Input id={id} type={visible ? 'text' : 'password'} autoComplete={newPassword ? 'new-password' : 'current-password'} required value={value} disabled={disabled} aria-invalid={mismatch || undefined} aria-describedby={rules || mismatch ? `${id}-hint` : undefined} onChange={e => onChange(e.target.value)} placeholder={label === '비밀번호 확인' ? '비밀번호를 다시 입력' : '비밀번호 입력'} />
            <Button type="button" variant="ghost" size="small" disabled={disabled} aria-label={`${label} ${visible ? '숨기기' : '보기'}`} aria-pressed={visible} onClick={() => setVisible(v => !v)}>{visible ? '숨기기' : '보기'}</Button>
        </div>
        {rules && <div className="auth-password-rules" id={`${id}-hint`} aria-live="polite">
            {([[checks.length, '8~64자'], [checks.letter, '영문 포함'], [checks.digit, '숫자 포함']] as const).map(([ok, text]) => <span key={text} className={ok ? 'auth-rule-met' : ''}>{ok ? '✓' : '○'} {text}</span>)}
        </div>}
        {mismatch && <p className="auth-field-error" id={`${id}-hint`}>비밀번호가 일치하지 않습니다.</p>}
    </div>;
}
