export interface SseEvent {event:string;data:string;id?:string}
// 단일 이벤트에 대한 방어 한도(UTF-16 코드 단위). 전체 스트림 크기는 제한하지 않는다.
export const MAX_SSE_EVENT_LENGTH=1024*1024;
export class SseParser {
  private buffer='';
  private scanned=0;
  private event='message';
  private data:string[]=[];
  private eventLength=0;
  private id:string|undefined;
  push(chunk:string):SseEvent[]{
    this.buffer+=chunk;
    const events:SseEvent[]=[];
    let start=0,i=this.scanned;
    for(;i<this.buffer.length;i++){
      const char=this.buffer[i];
      if(char!=='\r'&&char!=='\n')continue;
      if(char==='\r'&&i===this.buffer.length-1)break;
      const line=this.buffer.slice(start,i);
      if(char==='\r'&&this.buffer[i+1]==='\n')i++;
      start=i+1;
      if(line.length>MAX_SSE_EVENT_LENGTH)throw new Error('SSE 이벤트 크기 제한 초과');
      if(!line){
        if(this.data.length)events.push({event:this.event,data:this.data.join('\n'),id:this.id});
        this.event='message';this.data=[];this.eventLength=0;continue;
      }
      if(line.startsWith(':'))continue;
      this.eventLength+=line.length+1;
      if(this.eventLength>MAX_SSE_EVENT_LENGTH)throw new Error('SSE 이벤트 크기 제한 초과');
      const colon=line.indexOf(':');
      const field=colon<0?line:line.slice(0,colon);
      const value=colon<0?'':line.slice(colon+1).replace(/^ /,'');
      if(field==='event')this.event=value;
      else if(field==='data')this.data.push(value);
      else if(field==='id'&&!value.includes('\0'))this.id=value;
    }
    this.buffer=this.buffer.slice(start);
    this.scanned=i-start;
    if(this.buffer.length>MAX_SSE_EVENT_LENGTH)throw new Error('SSE 이벤트 크기 제한 초과');
    return events;
  }
}
export async function readSse(response:Response,onEvent:(event:SseEvent)=>void,signal?:AbortSignal,onActivity?:()=>void):Promise<void>{
  if(!response.ok||response.headers.get('Content-Type')?.split(';')[0].trim().toLowerCase()!=='text/event-stream'||!response.body)throw new Error('SSE 응답 형식 오류');
  const reader=response.body.getReader(),decoder=new TextDecoder(),parser=new SseParser();
  const abort=()=>{void reader.cancel().catch(()=>{});};
  const publish=(events:SseEvent[])=>{for(const event of events){if(signal?.aborted)break;onEvent(event);}};
  signal?.addEventListener('abort',abort,{once:true});if(signal?.aborted)abort();
  try{
    while(!signal?.aborted){
      const {value,done}=await reader.read();if(done||signal?.aborted)break;
      onActivity?.();publish(parser.push(decoder.decode(value,{stream:true})));
    }
    if(!signal?.aborted)publish(parser.push(decoder.decode()));
  }finally{signal?.removeEventListener('abort',abort);await reader.cancel().catch(()=>{});reader.releaseLock();}
}
