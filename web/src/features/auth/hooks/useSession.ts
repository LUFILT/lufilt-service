import {useEffect,useState,useSyncExternalStore} from 'react';
import {ApiClient,ApiError} from '../../../shared/api/client';
import {parseWorkspaceId} from '../memberDto';
import {describeError} from '../../../shared/api/errors';
export function useSession(client:ApiClient,hasLink:boolean){
 const session=useSyncExternalStore(client.subscribe,client.getSession,client.getSession);
 const [checking,setChecking]=useState(!hasLink),[logoutPending,setLogoutPending]=useState(false),[notice,setNotice]=useState('');
 useEffect(()=>{if(hasLink){setChecking(false);return;}let active=true;void client.refresh().then(async()=>{const revision=client.getSession().revision;const member=await client.json('/me',{auth:true});if(active&&client.getSession().revision===revision)client.setWorkspace(parseWorkspaceId(member));}).catch(error=>{if(active&&(!(error instanceof ApiError)||error.status!==401))setNotice(describeError(error));}).finally(()=>{if(active)setChecking(false);});return()=>{active=false;};},[client,hasLink]);
 const logout=async()=>{setLogoutPending(true);setNotice('');try{await client.logout();}catch(error){setNotice('로컬 세션을 종료했지만 서버 로그아웃 확인에 실패했습니다. '+describeError(error));}finally{setLogoutPending(false);}};
 return {session,checking,logoutPending,notice,logout};
}
