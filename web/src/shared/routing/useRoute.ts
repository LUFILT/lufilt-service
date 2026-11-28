import {useCallback,useEffect,useState,useRef} from 'react';
import {parseRoute,routeHref,defaultFilters,type Route} from './routes';
import {nextDetailOrigin,readDetailOrigin,detailBackLabel} from './detailOrigin';

const read = () => parseRoute(location.pathname,location.search);
export function useRoute(allowLeave:()=>boolean=()=>true) {
    const [route,setRoute] = useState(read);
    const routeRef = useRef(route);
    const originRef = useRef(readDetailOrigin(history.state));
    useEffect(() => {
        const pop = () => {
            if (allowLeave()) {
                const parsed=read();
                routeRef.current=parsed;
                originRef.current=readDetailOrigin(history.state);
                setRoute(parsed);
            } else {
                history.pushState({detailOrigin:originRef.current},'',routeHref(routeRef.current));
            }
        };
        window.addEventListener('popstate',pop);
        return () => window.removeEventListener('popstate',pop);
    },[allowLeave]);
    const navigate = useCallback((next:Route,replace=false) => {
        const url=routeHref(next);
        if (routeHref(routeRef.current)===url) return true;
        if (!allowLeave()) return false;
        const origin=next.page==='detail'?nextDetailOrigin(routeRef.current.page,history.state,replace):null;
        // 모든 상세 진입점에서 하나의 복귀 정책을 사용한다.
        const state=origin?{detailOrigin:origin,...(['trend-list','categories'].includes(origin.page)?{trendListDepth:origin.depth}:{})}:null;
        if (replace) history.replaceState(state,'',url);
        else history.pushState(state,'',url);
        const parsed=read();
        routeRef.current=parsed;
        originRef.current=origin;
        setRoute(parsed);
        return true;
    },[allowLeave]);
    const backFromDetail=useCallback(()=>{
        const origin=readDetailOrigin(history.state);
        if(origin){history.go(-origin.depth);return;}
        navigate({page:'discover',filters:{...defaultFilters}});
    },[navigate]);
    return {route,navigate,backFromDetail,backLabel:detailBackLabel(route.page==='detail'?readDetailOrigin(history.state):null)};
}
