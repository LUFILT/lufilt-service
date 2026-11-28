import { Button } from './Button';
import {Component,type ReactNode} from 'react';
export class ErrorBoundary extends Component<{children:ReactNode},{failed:boolean}>{
 state={failed:false};
 static getDerivedStateFromError(){return {failed:true};}
 render(){return this.state.failed?<section className="api-state" role="alert"><b>화면을 표시할 수 없습니다.</b><p>페이지를 새로고침해 주세요.</p><Button onClick={()=>location.reload()}>새로고침</Button></section>:this.props.children;}
}
