/** Content slot only. Approved legal text must be supplied before public launch. */
export function LegalPage({kind}:{kind:'terms'|'privacy'}) {
 return <main id="main-content" tabIndex={-1} className="main legal-page"><article><h1 className="signal-title">{kind==='terms'?'이용약관':'개인정보 처리방침'}</h1><p className="legal-pending" role="status">정식 문서 등록 전입니다. 서비스 공개 전에 확정된 내용을 게시할 예정입니다.</p></article></main>;
}
