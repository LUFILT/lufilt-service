/** Presentation-neutral state for a single server query. */
export interface ResourceState<T>{status:'loading'|'success'|'error';data?:T;error?:string;retryAt?:number}
