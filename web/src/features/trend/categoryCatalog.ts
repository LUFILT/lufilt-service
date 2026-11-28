import {list,object,text,type ApiClient} from '../../shared/api/client';

export interface Category {categoryId:string;name:string;displayOrder:number;inNav:boolean}
// SQL의 카테고리 식별자 규칙. 표시 순서는 서버에서 결정한다.
export const isCategoryId=(id:string)=>id==='OTHER'||/^[0-9]{1,4}$/.test(id);
export function parseCategories(raw:unknown):Category[]{
    // 상세 설계서에 JSON envelope가 없으므로 배열 및 items 배열을 수용한다.
    const rows=list(Array.isArray(raw)?raw:object(raw).items);
    const ids=new Set<string>(),orders=new Set<number>();
    return rows.map(value=>{
        const row=object(value),categoryId=text(row.categoryId),name=text(row.name),displayOrder=row.displayOrder,inNav=row.inNav;
        if(!isCategoryId(categoryId)||!name.trim()||typeof displayOrder!=='number'||!Number.isInteger(displayOrder)||displayOrder<=0||typeof inNav!=='boolean'||ids.has(categoryId)||orders.has(displayOrder))throw new Error('분야 목록 응답 형식 오류');
        ids.add(categoryId);orders.add(displayOrder);
        return {categoryId,name,displayOrder,inNav};
    }).sort((a,b)=>a.displayOrder-b.displayOrder);
}
export async function getCategories(client:ApiClient,signal:AbortSignal){return parseCategories(await client.json('/categories',{signal}));}
export const categoryName=(catalog:Category[],id:string)=>catalog.find(c=>c.categoryId===id)?.name??'기타';
