import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Input } from '../../../shared/ui/FormControl';
import { Button } from '../../../shared/ui/Button';
import { BrandLogo } from '../../../shared/ui/BrandLogo';
import { ApiClient, ApiError } from '../../../shared/api/client';
import { describeError, retryAt } from '../../../shared/api/errors';
import { Modal } from '../../../shared/ui/Modal';
import { login, signup, checkEmailAvailability, verifySignup, requestPasswordReset, confirmPasswordReset } from '../api';
import { validEmail, validPassword, type MailLinkKind } from '../credentials';
import { PasswordField } from './PasswordField';

type AuthMode = 'login' | 'signup' | 'forgot' | 'google' | 'verify' | 'reset';
const TITLES: Record<AuthMode,string> = { login: '로그인', signup: '계정 만들기', forgot: '비밀번호 찾기', google: 'Google로 계속하기', verify: '이메일 인증', reset: '새 비밀번호 설정' };
const SUBTITLES: Record<AuthMode,string> = { login: 'LUFILT에서 새로운 트렌드를 발견하세요.', signup: '이메일로 나만의 작업실을 만들어 보세요.', forgot: '가입한 이메일로 재설정 링크를 요청하세요.', google: 'Google 계정으로 LUFILT에 연결하세요.', verify: '가입을 완료하고 작업실을 시작하세요.', reset: '새로운 비밀번호를 설정하세요.' };

export function LoginDialog({ client, token, linkKind, consentRequired = false, onDone, onClose, previewLogin }: {
    client: ApiClient; token: string; linkKind?: MailLinkKind; consentRequired?: boolean;
    onDone: () => void; onClose: () => void; previewLogin?: () => void;
}) {
    const [mode, setMode] = useState<AuthMode>(linkKind === 'reset' ? 'reset' : linkKind || token ? 'verify' : consentRequired ? 'google' : 'login');
    // 개발 전용 설정입니다. 실제 계정의 비밀번호를 사용하지 마세요.
    const previewEmail = import.meta.env.DEV && previewLogin ? String(import.meta.env.VITE_PREVIEW_EMAIL ?? '').trim() : '';
    const previewPassword = import.meta.env.DEV && previewLogin ? String(import.meta.env.VITE_PREVIEW_PASSWORD ?? '') : '';
    const [email, setEmail] = useState('');
    const [checkedEmail, setCheckedEmail] = useState('');
    const [password, setPassword] = useState('');
    const [confirmation, setConfirmation] = useState('');
    const [age, setAge] = useState(false);
    const [terms, setTerms] = useState(false);
    const [stage, setStage] = useState(0);
    const [busy, setBusy] = useState(false);
    const [status, setStatus] = useState('');
    const [error, setError] = useState('');
    const [until, setUntil] = useState(0);
    const [now, setNow] = useState(Date.now);
    const pending = useRef(false);
    const emailOk = validEmail(email);
    const passwordOk = validPassword(password);
    const matches = passwordOk && password === confirmation;
    const consent = age && terms;
    const limited = now < until;
    const isSignup = mode === 'signup', isReset = mode === 'reset', isVerify = mode === 'verify';
    const locked = busy || !!status;
    const emailConfirmed = isSignup && checkedEmail !== '' && checkedEmail === email;
    const needsEmailCheck = isSignup && !emailConfirmed;
    const ready = mode === 'login' ? emailOk && !!password : isSignup ? emailConfirmed && matches && consent : mode === 'forgot' ? emailOk : isVerify ? !!token : isReset ? !!token && matches : consent;

    // 제한 응답의 Retry-After를 모드 변경이나 다시 클릭으로 우회하지 않는다.
    useEffect(() => { if (!limited) return; const timer = window.setInterval(() => setNow(Date.now()), 1000); return () => window.clearInterval(timer); }, [limited]);
    function clearSecrets() { setPassword(''); setConfirmation(''); }
    function switchMode(next: AuthMode) {
        if (busy) return;
        clearSecrets(); setCheckedEmail(''); setMode(next); setEmail(''); setAge(false); setTerms(false); setStage(0); setStatus(''); setError('');
    }
    function changeEmail(value: string) {
        if (pending.current || emailConfirmed) return;
        setEmail(value); setError(''); setAge(false); setTerms(false);
    }
    // 이메일을 변경하려면 기존 확인과 이후 가입 입력을 모두 초기화한다.
    function restartEmail() {
        if (pending.current) return;
        setCheckedEmail(''); clearSecrets(); setAge(false); setTerms(false); setStage(0); setError('');
    }
    async function confirmEmail() {
        if (pending.current || Date.now() < until || !needsEmailCheck || !emailOk) return;
        pending.current = true; setBusy(true); setError('');
        const candidate = email.trim();
        try {
            const available = previewLogin
                ? candidate.toLowerCase() !== previewEmail.toLowerCase()
                : await checkEmailAvailability(client, candidate);
            if (!available) { setError('이미 가입된 이메일입니다. 로그인하거나 다른 이메일을 입력해 주세요.'); return; }
            setEmail(candidate); setCheckedEmail(candidate); setStage(1);
        } catch (cause) {
            setError(cause instanceof ApiError && [404,405,501].includes(cause.status)
                ? '이메일 중복 확인 서비스를 사용할 수 없습니다. 잠시 후 다시 시도해 주세요.'
                : describeError(cause));
            setUntil(retryAt(cause)); setNow(Date.now());
        } finally { pending.current = false; setBusy(false); }
    }
    function changePassword(value: string) {
        setPassword(value); setError(''); setAge(false); setTerms(false);
        if (validPassword(value)) setStage(previous => Math.max(previous, 2));
    }
    function changeConfirmation(value: string) {
        setConfirmation(value); setError(''); setAge(false); setTerms(false);
        if (passwordOk && value === password) setStage(previous => Math.max(previous, 3));
    }
    function openGoogle(withConsent: boolean) {
        if (previewLogin) { setError('Google 연결은 운영 API에서 사용할 수 있습니다.'); return; }
        if (limited || pending.current) return;
        clearSecrets(); window.location.assign(client.googleAuthorizationUrl(withConsent));
    }
    async function submit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (pending.current || Date.now() < until || status) return;
        if (needsEmailCheck) { await confirmEmail(); return; }
        if (!ready) return;
        if (mode === 'google') { openGoogle(true); return; }
        pending.current = true; setBusy(true); setError('');
        try {
            if (previewLogin) {
                // 로컬 전용 계정이며 운영 서버에 이메일/비밀번호를 전송하지 않는다.
                if (mode === 'login' && previewEmail && previewPassword && email.trim() === previewEmail && password === previewPassword) { clearSecrets(); previewLogin(); onDone(); }
                else if (mode === 'login') setError('이메일과 비밀번호를 확인해 주세요.');
                else { clearSecrets(); setStatus('시연 전용 · 입력 절차 확인이 완료되었습니다.'); }
            } else if (mode === 'login') {
                await login(client, email.trim(), password); clearSecrets(); onDone();
            } else if (isSignup) {
                await signup(client, email.trim(), password, consent); clearSecrets(); setStatus('가입 확인 메일을 요청했습니다. 24시간 이내에 메일의 링크를 열어 가입을 완료해 주세요.');
            } else if (mode === 'forgot') {
                await requestPasswordReset(client, email.trim()); setStatus('가입된 이메일이라면 재설정 메일이 발송됩니다. 링크는 30분 동안 유효합니다.');
            } else if (isVerify) {
                await verifySignup(client, token); onDone();
            } else if (isReset) {
                await confirmPasswordReset(client, token, password); clearSecrets(); setStatus('비밀번호를 변경했습니다. 새 비밀번호로 다시 로그인해 주세요.');
            }
        } catch (cause) {
            // 중복 확인 후 다른 요청에서 먼저 가입할 수 있으므로 서버의 최종 409를 처리한다.
            if (isSignup && cause instanceof ApiError && cause.status === 409 && cause.code === 'EMAIL_ALREADY_EXISTS') {
                setCheckedEmail(''); clearSecrets(); setAge(false); setTerms(false); setStage(0);
            }
            setError(describeError(cause)); setUntil(retryAt(cause)); setNow(Date.now());
        }
        finally { pending.current = false; setBusy(false); }
    }
    const showEmail = ['login', 'signup', 'forgot'].includes(mode);
    const showPassword = mode === 'login' || isReset || (isSignup && emailConfirmed);
    const showConfirm = (isReset || (isSignup && emailConfirmed)) && stage >= 2;
    const showConsent = mode === 'google' || (isSignup && emailConfirmed && stage >= 3);
    const buttonLabel = mode === 'login' ? '로그인' : isSignup ? (needsEmailCheck ? '이메일 중복 확인' : '가입하기') : mode === 'forgot' ? '재설정 메일 받기' : isVerify ? '가입 완료' : isReset ? '비밀번호 변경' : 'Google로 계속하기';
    return <Modal title={TITLES[mode]} onClose={onClose} busy={busy} className="auth-modal">
        <div className="auth-layout">
            <aside className="auth-brand-panel" aria-hidden="true">
                <BrandLogo />
                <div className="auth-brand-copy"><span>DISCOVER · CREATE</span><strong>트렌드를 읽고,<br/>다음 콘텐츠를<br/>발견하세요.</strong><p>데이터에서 발견한 신호를<br/>나만의 콘텐츠 기획으로.</p></div>
                <svg className="auth-brand-chart" viewBox="0 0 280 144" fill="none"><path d="M0 126H280M0 94H280M0 62H280M0 30H280" stroke="currentColor" opacity=".15"/><g fill="var(--brand-clear-blue)" opacity=".20"><rect x="8" y="88" width="24" height="38" rx="3"/><rect x="48" y="73" width="24" height="53" rx="3"/><rect x="88" y="80" width="24" height="46" rx="3"/><rect x="128" y="54" width="24" height="72" rx="3"/><rect x="168" y="63" width="24" height="63" rx="3"/><rect x="208" y="37" width="24" height="89" rx="3"/></g><rect x="248" y="14" width="24" height="112" rx="3" fill="var(--brand-clear-blue)"/><path d="M20 78L60 60L100 67L140 42L180 49L220 24L260 5" stroke="var(--brand-clear-blue)" strokeWidth="2.5"/><circle cx="260" cy="5" r="5" fill="var(--brand-apricot)"/></svg>
            </aside>
            <form onSubmit={submit} className="auth-form">
                <p className="auth-description">{SUBTITLES[mode]}</p>
                {isSignup && !status && <div className="auth-progress" aria-label={`가입 단계 ${stage + 1}/4`}>{[0,1,2,3].map(n=><span key={n} className={n<=stage?'auth-step-active':''}/>)}<small>{stage+1}/4</small></div>}
                {status ? <div className="auth-result"><span aria-hidden="true">✓</span><p role="status">{status}</p><Button type="button" variant="primary" onClick={()=>switchMode('login')}>로그인으로 돌아가기</Button></div> : <>
                    {showEmail && <label className="auth-field"><span>이메일</span><Input type="email" autoComplete="email" placeholder="name@example.com" required value={email} disabled={locked} readOnly={emailConfirmed} onChange={e=>changeEmail(e.target.value)} /></label>}
                    {emailConfirmed && <div className="auth-email-confirmed"><span role="status">{previewLogin?'테스트 기준 중복 확인 완료':'사용 가능한 이메일입니다.'}</span><Button variant="ghost" size="small" type="button" disabled={locked} onClick={restartEmail}>이메일 다시 확인</Button></div>}
                    {needsEmailCheck && <p className="auth-description">중복 확인을 완료하면 비밀번호를 입력할 수 있습니다.</p>}
                    {showPassword && <PasswordField key={`${mode}-password`} label={isReset?'새 비밀번호':'비밀번호'} value={password} onChange={changePassword} disabled={locked} newPassword={isSignup||isReset} rules={isSignup||isReset}/>}
                    {showConfirm && <PasswordField key={`${mode}-confirmation`} label="비밀번호 확인" value={confirmation} onChange={changeConfirmation} disabled={locked} newPassword mismatch={!!confirmation && confirmation!==password}/>}
                    {showConsent && <fieldset className="auth-consents"><legend>필수 동의</legend><label className="auth-consent"><input type="checkbox" checked={age} disabled={locked} onChange={e=>setAge(e.target.checked)}/><span>만 14세 이상입니다. (필수)</span></label><label className="auth-consent"><input type="checkbox" checked={terms} disabled={locked} onChange={e=>setTerms(e.target.checked)}/><span><a href="/terms" target="_blank" rel="noopener noreferrer">이용약관</a> 및 <a href="/privacy" target="_blank" rel="noopener noreferrer">개인정보 처리방침</a>에 동의합니다. (필수)</span></label></fieldset>}
                    {(isVerify||isReset)&&!token&&<p role="alert" className="auth-field-error">인증 링크가 없거나 잘못되었습니다. 새 링크를 요청해 주세요.</p>}
                    {mode==='login'&&<div className="auth-forgot"><Button variant="ghost" type="button" size="small" disabled={busy} onClick={()=>switchMode('forgot')}>비밀번호를 잊으셨나요?</Button></div>}
                    {error&&<p className="auth-field-error" role="alert">{error}</p>}
                    {limited&&<p role="status" className="auth-description">{Math.ceil((until-now)/1000)}초 후 다시 시도할 수 있습니다.</p>}
                    <Button variant="primary" type="submit" disabled={locked||limited||!(needsEmailCheck?emailOk:ready)}>{busy?'처리 중…':buttonLabel}</Button>
                    {(mode==='login'||isSignup)&&<><div className="auth-divider"><span>또는</span></div><Button type="button" disabled={busy||limited} onClick={()=>switchMode('google')}><span className="auth-google-mark" aria-hidden="true">G</span> Google로 계속하기</Button></>}
                    {mode==='google'&&<Button type="button" disabled={busy||limited} onClick={()=>openGoogle(false)}>동의 없이 기존 계정으로 로그인</Button>}
                    <div className="auth-switch"><span>{mode==='login'?'아직 계정이 없으신가요?':isSignup?'이미 계정이 있으신가요?':''}</span><Button variant="ghost" type="button" disabled={busy} onClick={()=>switchMode(mode==='login'?'signup':'login')}>{mode==='login'?'회원가입':'로그인으로 돌아가기'}</Button></div>
                </>}
            </form>
        </div>
    </Modal>;
}
