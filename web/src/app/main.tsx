import React from 'react';
import {createRoot} from 'react-dom/client';
import {ApiClient} from '../shared/api/client';
import App from '../pages/App';
import '../shared/styles/index.css';
import {ErrorBoundary} from '../shared/ui/ErrorBoundary';

/**
 * Lufilt — Trend Intelligence Platform
 *
 * @author Lucium
 * @copyright 2026 Lucium
 */

const el=document.getElementById('root');
if(!el)throw new Error('root element missing');
const root=createRoot(el);
const render=(client:ApiClient,previewLogin?:()=>void)=>root.render(<React.StrictMode><ErrorBoundary><App client={client} previewLogin={previewLogin}/></ErrorBoundary></React.StrictMode>);
// Vite production build folds DEV to false. No development transport is selected in production.
if(import.meta.env.DEV&&import.meta.env.VITE_MODE!=='live'){
  void import('../dev/createPreviewClient').then(({createPreviewClient})=>{const demo=createPreviewClient();render(demo.client,demo.login);}).catch(()=>root.render(<main id="main-content" tabIndex={-1} className="main" role="alert">시연 데이터 초기화에 실패했습니다.</main>));
}else{
  const origin=import.meta.env.VITE_API_ORIGIN;
  if(!origin)root.render(<main id="main-content" tabIndex={-1} className="main"><section className="api-state"><h1>LUFILT</h1><p>VITE_API_ORIGIN을 설정한 뒤 다시 빌드해 주세요.</p></section></main>);
  else try{if(!import.meta.env.DEV&&new URL(origin).protocol!=='https:')throw new Error('HTTPS required');render(new ApiClient(origin));}catch{root.render(<main id="main-content" tabIndex={-1} className="main"><div className="api-state">API Origin 설정을 확인해 주세요.</div></main>);}
}
