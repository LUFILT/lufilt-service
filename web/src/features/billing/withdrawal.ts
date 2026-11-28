import {ApiClient,list,numberOrNull,object,query,text} from '../../shared/api/client';
export interface RefundableOrder {orderId:string;productName:string;amountKrw:number;credits:number}
// 첫 페이지에 환불 가능 주문이 없다고 전체가 없다고 판단하지 않는다.
export async function refundableOrders(client:ApiClient,signal:AbortSignal):Promise<RefundableOrder[]>{
 const result:RefundableOrder[]=[];const seen=new Set<string>();const orderIds=new Set<string>();let cursor:string|undefined;
 do {const page=object(await client.json('/billing/orders'+query({limit:20,cursor}),{auth:true,workspace:true,signal}));for(const raw of list(page.items)){const row=object(raw);const id=text(row.orderId);if(orderIds.has(id))continue;orderIds.add(id);const refund=object(row.refundable);const amount=numberOrNull(refund.amountKrw),credits=numberOrNull(refund.credits);if(amount===null||credits===null||amount<0||credits<0)throw new Error('환불 가능 금액 응답 오류');if(amount>0&&credits>0)result.push({orderId:id,productName:text(row.productName),amountKrw:amount,credits});}cursor=page.nextCursor===null?undefined:text(page.nextCursor);if(cursor){if(seen.has(cursor))throw new Error('커서 반복');seen.add(cursor);}}while(cursor);
 return result;
}
