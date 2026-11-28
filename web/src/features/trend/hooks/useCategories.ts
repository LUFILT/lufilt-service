import {useCallback} from 'react';
import type {ApiClient} from '../../../shared/api/client';
import {useResource} from '../../../shared/hooks/useResource';
import {getCategories} from '../categoryCatalog';
export function useCategories(client:ApiClient){
 const load=useCallback((signal:AbortSignal)=>getCategories(client,signal),[client]);
 return useResource('catalog',load);
}
