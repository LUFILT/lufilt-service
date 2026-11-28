import { useState } from 'react';
import { query, type ApiClient } from '../../../shared/api/client';
import { useParsedApi } from '../../../shared/hooks/useApiResource';
import { parseDashboardWatch, parseDashboardHistory, parseDashboardProjects } from '../dashboardApi';

export function useDashboard(client: ApiClient, scope: number, roundRevision: number) {
    const [state, setState] = useState('');
    const [sort, setSort] = useState('forecast');
    const watch = useParsedApi(client, '/watchlist?sort=forecast&limit=3', scope, parseDashboardWatch, false, roundRevision);
    const list = useParsedApi(client, '/watchlist' + query({ state, sort, limit: 5 }), scope, parseDashboardWatch, false, roundRevision);
    const history = useParsedApi(client, '/watchlist/history?period=7d&limit=4', scope, parseDashboardHistory, false, roundRevision);
    const projects = useParsedApi(client, '/projects?status=IN_PROGRESS%2CREVIEW&limit=1', scope, parseDashboardProjects);
    return { watch, list, history, projects, state, setState, sort, setSort };
}
