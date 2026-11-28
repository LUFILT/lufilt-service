interface Props { total?: number | null; rising?: number | null; }
/** The bar represents the observed share, not a forecast or a probability. */
export function SignalShare({total,rising}:Props){
 const valid=typeof total==='number'&&Number.isFinite(total)&&total>0&&typeof rising==='number'&&Number.isFinite(rising)&&rising>=0&&rising<=total;
 const percent=valid&&typeof total==='number'&&typeof rising==='number'?Math.round((rising/total)*100):null;
 return <span className="signal-share"><span className="signal-share-track" aria-hidden="true"><svg viewBox="0 0 100 4" preserveAspectRatio="none"><rect width="100" height="4" rx="1" className="signal-share-bg"/>{percent!==null&&<rect width={percent} height="4" rx="1" className="signal-share-fill"/>}</svg></span><span className="signal-share-value num">{percent===null?'—':`${percent}%`}</span></span>;
}
