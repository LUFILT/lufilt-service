import type { ApiClient } from '../../shared/api/client';
import { useParsedApi, useParsedPages } from '../../shared/hooks/useApiResource';
import { parseWallet, parseProducts, parseOrder, parseOrders, orderIdentity, parseUsagePage, usageIdentity } from './billingDto';

export const useWallet = (client: ApiClient, scope: number) => useParsedApi(client, '/billing/wallet', scope, parseWallet);
export const useBillingProducts = (client: ApiClient) => useParsedApi(client, '/billing/products', 0, parseProducts, false, 0, false);
export const useOrders = (client: ApiClient, scope: number) => useParsedPages(client, '/billing/orders?limit=20', scope, parseOrders, orderIdentity);
export const useOrder = (client: ApiClient, scope: number, id: string) => useParsedApi(client, `/billing/orders/${encodeURIComponent(id)}`, scope, parseOrder);
export const useUsage = (client: ApiClient, scope: number, path: string) => useParsedPages(client, path, scope, parseUsagePage, usageIdentity);
