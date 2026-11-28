import {ApiClient} from '../../shared/api/client';
export const wallet=(c:ApiClient,signal?:AbortSignal)=>c.json('/billing/wallet',{auth:true,workspace:true,signal});
export const products=(c:ApiClient,signal?:AbortSignal)=>c.json('/billing/products',{signal});
export const order=(c:ApiClient,id:string,signal?:AbortSignal)=>c.json(`/billing/orders/${encodeURIComponent(id)}`,{auth:true,workspace:true,signal});
export const createOrder=(c:ApiClient,productId:string,key:string)=>c.json('/billing/orders',{method:'POST',auth:true,workspace:true,body:{productId},idempotencyKey:key});
export const confirmOrder=(c:ApiClient,id:string,paymentKey:string,key:string)=>c.json(`/billing/orders/${encodeURIComponent(id)}/confirm`,{method:'POST',auth:true,workspace:true,body:{paymentKey},idempotencyKey:key});
export const refundOrder=(c:ApiClient,id:string,key:string)=>c.json(`/billing/orders/${encodeURIComponent(id)}/refunds`,{method:'POST',auth:true,workspace:true,idempotencyKey:key});
