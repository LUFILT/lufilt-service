import {useLayoutEffect,useRef,type ReactNode} from 'react';
import type {ResourceState} from '../hooks/useResource';
import {AsyncState} from './AsyncState';

interface ResourcePanelProps<T> {
    resource: ResourceState<T> & {retry:()=>void;notice?:string};
    children: (data:T)=>ReactNode;
    placeholder?: ReactNode;
    stable?: 'list'|'chart'|'content';
}

/** Preserve the previous result's geometry only, never its data under a new filter. */
function StableSlot({kind,loading,children}:{kind:NonNullable<ResourcePanelProps<unknown>['stable']>;loading:boolean;children:ReactNode}) {
    const element=useRef<HTMLDivElement>(null);
    const measured=useRef<{width:number;height:number}|null>(null);
    useLayoutEffect(()=>{
        const node=element.current;
        if (!node) return;
        const previous=measured.current;
        if (loading) {
            // Keep the space while awaiting the new query; responsive width changes invalidate the measurement.
            const width=node.getBoundingClientRect().width;
            if(previous && Math.abs(width-previous.width)<1) node.style.minBlockSize=`${previous.height}px`;
            const resize=new ResizeObserver(()=>{
                if(previous && Math.abs(node.getBoundingClientRect().width-previous.width)>=1) node.style.removeProperty('min-block-size');
            });
            resize.observe(node);
            return ()=>{resize.disconnect();node.style.removeProperty('min-block-size');};
        }
        node.style.removeProperty('min-block-size');
        const measure=()=>{const rect=node.getBoundingClientRect();measured.current={width:rect.width,height:rect.height};};
        measure();
        const resize=new ResizeObserver(measure);
        resize.observe(node);
        return ()=>resize.disconnect();
    },[loading]);
    return <div ref={element} className={`resource-slot resource-slot-${kind}`} aria-busy={loading}>{children}</div>;
}

export function ResourcePanel<T>({resource,children,placeholder,stable}:ResourcePanelProps<T>) {
    const loading=resource.status==='loading';
    const content=<>{resource.notice&&<p role="status" className="small muted">{resource.notice}</p>}<AsyncState loading={loading} error={resource.error} retryAt={resource.retryAt} onRetry={resource.retry} placeholder={placeholder}>{resource.data!==undefined?children(resource.data):null}</AsyncState></>;
    return stable?<StableSlot kind={stable} loading={loading}>{content}</StableSlot>:content;
}
