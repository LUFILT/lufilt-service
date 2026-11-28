export interface MonitorFilters {
    q: string;
    input: string;
    state: string;
    category: string;
    sort: string;
    limit: number;
    period: string;
    historyState: string;
}
export const initialMonitorFilters: MonitorFilters = {q:'',input:'',state:'',category:'',sort:'forecast',limit:10,period:'7d',historyState:''};
