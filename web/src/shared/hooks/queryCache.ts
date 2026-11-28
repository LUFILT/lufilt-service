/** Explicit opt-in, in-memory query cache. Keys must include every data/policy condition. */
export interface QueryCachePolicy { owner: object; namespace: string; maxAgeMs: number }
interface Cached { value: unknown; expires: number }
interface Store { values: Map<string,Cached>; generation: number; pending: Map<string,Pending> }
interface Pending { controller: AbortController; users: number; promise: Promise<unknown> }
const stores=new WeakMap<object,Store>();
function store(owner:object):Store { let s=stores.get(owner); if(!s){s={values:new Map(),generation:0,pending:new Map()};stores.set(owner,s);}return s; }
const cacheKey=(p:QueryCachePolicy,key:string)=>JSON.stringify([p.namespace,key]);
export function readQuery<T>(p:QueryCachePolicy,key:string):{data:T}|undefined {
 const values=stores.get(p.owner)?.values,k=cacheKey(p,key);
 const v=values?.get(k);
 if(!v)return undefined;
 if(v.expires<=Date.now()){values?.delete(k);return undefined;}
 return {data:v.value as T};
}
export function evictQuery(p:QueryCachePolicy,key:string){store(p.owner).values.delete(cacheKey(p,key));}
export function clearQueryCache(owner:object){const s=store(owner);s.generation++;s.values.clear();for(const task of s.pending.values())task.controller.abort();s.pending.clear();}
/** Deduplicate only opted-in safe queries; abort when the last subscriber leaves. */
export function fetchQuery<T>(p:QueryCachePolicy,key:string,load:(signal:AbortSignal)=>Promise<T>,signal:AbortSignal):Promise<T>{
 if(signal.aborted)return Promise.reject(new DOMException('Aborted','AbortError'));
 const s=store(p.owner),k=cacheKey(p,key);let task=s.pending.get(k);
 if(!task||task.controller.signal.aborted){
  const controller=new AbortController(),generation=s.generation;
  const next:Pending={controller,users:0,promise:Promise.resolve().then(()=>load(controller.signal)).then(value=>{
   if(controller.signal.aborted||generation!==s.generation)throw new DOMException('Aborted','AbortError');
   const now=Date.now();for(const [id,entry] of s.values)if(entry.expires<=now)s.values.delete(id);
   if(p.maxAgeMs>0)s.values.set(k,{value,expires:now+p.maxAgeMs});while(s.values.size>64){const first=s.values.keys().next();if(!first.done)s.values.delete(first.value);}
   return value;
  }).finally(()=>{if(s.pending.get(k)===next)s.pending.delete(k);})};
  task=next;s.pending.set(k,task);
 }
 const active=task;active.users++;
 return new Promise<T>((resolve,reject)=>{
  let finished=false;
  const release=()=>{if(finished)return false;finished=true;signal.removeEventListener('abort',abort);active.users--;if(active.users===0&&s.pending.get(k)===active){s.pending.delete(k);active.controller.abort();}return true;};
  const abort=()=>{if(release())reject(new DOMException('Aborted','AbortError'));};
  signal.addEventListener('abort',abort,{once:true});
  active.promise.then(v=>{if(release())resolve(v as T);},e=>{if(release())reject(e);});
 });
}
