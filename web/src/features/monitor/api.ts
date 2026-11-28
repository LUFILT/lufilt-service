import {ApiClient,list,object,text} from '../../shared/api/client';
export type AlertMode='INSTANT'|'OFF';
export async function watchIds(client:ApiClient,signal:AbortSignal){const data=object(await client.json('/watchlist/ids',{auth:true,signal}));return list(data.topicIds).map(text);}
export const addWatch=(client:ApiClient,ids:string[],alertMode:AlertMode='INSTANT')=>{if(ids.length<1||ids.length>20)throw new Error('관심 키워드는 1~20개까지 추가할 수 있습니다.');return client.json('/watchlist',{method:'POST',auth:true,body:{topicIds:ids,alertMode}});};
export const removeWatch=(client:ApiClient,id:string)=>client.json(`/watchlist/${encodeURIComponent(id)}`,{method:'DELETE',auth:true});
export const setWatchMode=(client:ApiClient,id:string,alertMode:AlertMode)=>client.json(`/watchlist/${encodeURIComponent(id)}`,{method:'PATCH',auth:true,body:{alertMode}});
