import {TraceError,ensure,integer,nativeLabel,page} from './common.mjs';
export {TraceError,ensure,page} from './common.mjs';
import {DEBUG,EXTENDED,decodeDebug,debugSummary} from './debug.mjs';
import {parse} from 'csv-parse/sync';

export const NET='mode,elapsed_ms,kind,event,interval_ms,rx_bytes,tx_bytes,rx_packets,tx_packets,wifi_rx,wifi_tx,mobile_rx,mobile_tx,fg_rx,fg_tx,other_state_rx,other_state_tx,metered_rx,metered_tx';
export const SO='start_us,duration_us,cpu_us,tid,library,symbol,status';
const metrics=NET.split(',').slice(5);
export const maxBytes=8*1024*1024;
const eventLabels=new Set([
 '页面进入前台','页面暂停','页面不再可见','前台服务启动','前台服务停止','发生用户交互','使用应用快捷方式','应用待机分组变更',
 '已开启单应用追踪','已开启整机统计','共享 UID · 仅记录应用事件','统计已恢复','设备未提供流量计数','系统修订计数 · 暂停计入该区间',
 '系统计数已恢复','计数器回退 · 已重设基线','已建立流量基线','已停止监控','服务已结束','已停止 · 末次统计超时',
 '未满一个轮询周期，流量截至最近采样','末次读取失败，保留上次结果','系统流量统计暂不可用，正在重试',
 '系统活动事件暂不可用，正在重试','系统拒绝了统计访问','系统统计服务异常，请重新开启','通知已关闭，统计停止',
 '使用情况访问权限已关闭','应用已移除或标识已变更','系统时间已变更，请重新开始','启动失败，请检查通知与前台服务权限'
]);
function nativeRow(r){
  const {library,symbol,status}=r;
  ensure(nativeLabel.test(library)&&library.endsWith('.so')&&nativeLabel.test(symbol),'SO 库名或函数标识不符合格式。');
  ensure(['ok','error','sample'].includes(status),'原生事件类型无效。');
  const sample=status==='sample';
  const row={start_us:integer(r.start_us),duration_us:integer(r.duration_us,sample),
    cpu_us:integer(r.cpu_us,sample),tid:integer(r.tid),library,symbol,status};
  ensure(row.tid>0 && (!sample || (row.duration_us===null && row.cpu_us===null)),'采样点不能包含实测耗时。');
  return row;
}
function networkRow(r){
  const {mode,kind}=r;
  ensure(['app','device'].includes(mode)&&['session','activity','traffic'].includes(kind),'错误的流量类型。');
  const out={elapsed_ms:integer(r.elapsed_ms),kind,event:eventLabels.has(r.event)?r.event:'未识别的事件'};
  if(kind!=='traffic'){
    ensure(!r.interval_ms && metrics.every(k=>!r[k]),'非流量行包含流量数据。');
    return out;
  }
  out.event='流量增量';
  out.interval_ms=integer(r.interval_ms);
  ensure(out.interval_ms>0&&out.interval_ms<=out.elapsed_ms,'流量区间无效。');
  for(const k of metrics)out[k]=integer(r[k],!['rx_bytes','tx_bytes'].includes(k));
  return out;
}
export function decode(buffer){
  ensure(buffer.length>0 && buffer.length<=maxBytes,'文件为空或超过 8 MiB。');
  let rows,header;
  try {
    const text=new TextDecoder('utf-8',{fatal:true}).decode(buffer);
    header=text.split(/\r?\n/,1)[0];
    ensure([NET,SO,DEBUG,EXTENDED].includes(header),'请选择流迹流量、SO 或联调 CSV。');
    if(header===DEBUG||header===EXTENDED){
      ensure(buffer.length<=6*1024*1024&&!text.includes('"')&&text.split(/\r?\n/,20003).every(l=>l.length<=640),
        '联调文件超出限制或包含非法字段。');
    }
    // Limit input before allocating records, even on malformed files.
    ensure(text.split(/\r\n|\r|\n/,20003).length<=20002,'行数超过限制。');
    rows=parse(text,{columns:true,skip_empty_lines:true,max_record_size:1024});
  }catch(e){
    if(e instanceof TraceError)throw e;
    throw new TraceError('不是有效的 UTF-8 CSV，或列数不符。');
  }
  ensure(rows.length>0&&rows.length<=20000,'须包含 1 至 20000 条记录。');
  if(header===DEBUG||header===EXTENDED)return decodeDebug(rows);
  if(header===SO){
    const data=rows.map(nativeRow).sort((a,b)=>a.start_us-b.start_us);
    const sample=data[0].status==='sample';
    ensure(data.every(r=>(r.status==='sample')===sample),'采样点与实测调用不能混合。');
    if(!sample){sum(data,'duration_us');sum(data,'cpu_us');}
    return {type:sample?'samples':'calls',rows:data};
  }
  const mode=rows[0].mode;
  ensure(rows.every(r=>r.mode===mode),'请勿拼接不同会话。');
  const data=rows.map(networkRow);
  let last=0,end=0;
  for(const r of data){
    ensure(r.elapsed_ms>=last,'时间顺序错误。');last=r.elapsed_ms;
    if(r.kind==='traffic'){
      ensure(r.elapsed_ms-r.interval_ms>=end,'流量区间重叠。');end=r.elapsed_ms;
    }
  }
  return {type:'network',mode,rows:data};
}
function sum(rows,key){
  if(!rows.length||rows.some(r=>r[key]==null))return null;
  const n=rows.reduce((a,r)=>a+r[key],0);
  ensure(Number.isSafeInteger(n),'总量超出安全整数范围。');return n;
}
const rate=(bytes,ms)=>ms?Math.round(1000*bytes/ms):null;
const rank95=arr=>arr.slice().sort((a,b)=>a-b)[Math.ceil(arr.length*.95)-1];
export function traffic(s){
  ensure(s.type==='network','此工具只读流量；SO 数据请用 pulsetrace_so_hotspots。');
  return s.rows.filter(r=>r.kind==='traffic');
}
export function overview(s){
  if(s.type==='debug')return debugSummary(s);
  if(s.type!=='network'){
    const common={type:s.type,libraries:new Set(s.rows.map(r=>r.library)).size,
      threads:new Set(s.rows.map(r=>r.tid)).size,first_us:s.rows[0].start_us,last_start_us:s.rows.at(-1).start_us};
    return s.type==='samples'?{...common,samples:s.rows.length,semantics:'采样命中，不代表调用次数或耗时。'}:
      {...common,calls:s.rows.length,errors:s.rows.filter(r=>r.status==='error').length,
        p95_us:rank95(s.rows.map(r=>r.duration_us)),semantics:'已埋点调用的包含时间，父子调用会重叠。'};
  }
  const lines=traffic(s), total=Object.fromEntries(metrics.map(k=>[k,sum(lines,k)]));
  const observed=sum(lines,'interval_ms')??0,end=s.rows.at(-1).elapsed_ms;
  return {type:s.type,mode:s.mode,intervals:lines.length,activities:s.rows.filter(r=>r.kind==='activity').length,
    last_event_ms:end,observed_ms:observed,unobserved_ms:end-observed,
    last_interval_ms:lines.at(-1)?.elapsed_ms??null,missing_start_marker:!s.rows[0].event.startsWith('已开启'),
    totals:total,rx_Bps:rate(total.rx_bytes,observed),tx_Bps:rate(total.tx_bytes,observed),
    note:'仅汇总导出的完整区间；缺测不是零。系统可能延后记账。网络类型、计费和前台维度互有重叠。'};
}
export function timeline(s,{kind='all',from_ms=0,to_ms=Number.MAX_SAFE_INTEGER,offset=0,limit=30,include_idle=true}={}){
  traffic(s);ensure(to_ms>=from_ms,'结束时间早于开始时间。');
  const items=s.rows.filter(r=>r.elapsed_ms>=from_ms&&r.elapsed_ms<=to_ms&&
    (kind==='all'||r.kind===kind)&&(include_idle||r.kind!=='traffic'||r.rx_bytes+r.tx_bytes>0));
  return page(items,offset,limit);
}
export function peaks(s,{direction='both',limit=5}={}){
  const items=traffic(s).map(r=>{
    const bytes=(direction==='rx'?0:r.tx_bytes)+(direction==='tx'?0:r.rx_bytes);
    return {start_ms:r.elapsed_ms-r.interval_ms,end_ms:r.elapsed_ms,rx_bytes:r.rx_bytes,tx_bytes:r.tx_bytes,
      avg_Bps:rate(bytes,r.interval_ms),exact:bytes/r.interval_ms};
  }).sort((a,b)=>b.exact-a.exact).slice(0,limit).map(({exact,...rest})=>rest);
  return {direction,items};
}
export function compare(a,b){
  traffic(a);traffic(b);ensure(a.mode===b.mode,'整机与单应用统计不可直接对比。');
  const before=overview(a),after=overview(b);
  const delta=(x,y)=>x==null||y==null?null:y-x;
  return {mode:a.mode,baseline_ms:before.observed_ms,current_ms:after.observed_ms,
    rx_bytes_delta:delta(before.totals.rx_bytes,after.totals.rx_bytes),
    tx_bytes_delta:delta(before.totals.tx_bytes,after.totals.tx_bytes),
    rx_Bps_delta:delta(before.rx_Bps,after.rx_Bps),tx_Bps_delta:delta(before.tx_Bps,after.tx_Bps),
    note:'后者减前者。脱敏文件不含应用标识，无法验证是否来自相同应用。'};
}
export function nativeEvents(s,{library,symbol,tid,errors_only=false,from_us=0,to_us=Number.MAX_SAFE_INTEGER}={}){
  ensure(s.type!=='network','流量 CSV 不包含原生调用。请导入 SO CSV。');
  ensure(to_us>=from_us,'结束时间早于开始时间。');
  ensure(!errors_only||s.type!=='samples','CPU 采样不含调用结果。');
  return s.rows.filter(r=>(s.type!=='debug'||r.kind==='native')&&(!library||library===r.library)&&(!symbol||r.symbol===symbol)&&
    (!tid||r.tid===tid)&&(!errors_only||r.status==='error')&&r.start_us>=from_us&&r.start_us<=to_us);
}
export function hotspots(s,options={}){
  const {group_by='symbol',limit=15,sort}=options;
  const rows=nativeEvents(s,options),groups=new Map();
  for(const r of rows){
    const label=group_by==='library'?{library:r.library}:group_by==='thread'?{tid:r.tid}:{library:r.library,symbol:r.symbol};
    const key=JSON.stringify(label);
    if(!groups.has(key))groups.set(key,{label,records:[]});
    groups.get(key).records.push(r);
  }
  const sample=s.type==='samples';
  const by=sort??(sample?'count':'wall_us');
  ensure(!sample||by==='count','采样只可按命中数排序。');
  const items=Array.from(groups.values(),({label,records})=>{
    if(sample)return {...label,samples:records.length,share:records.length/rows.length};
    const times=records.map(r=>r.duration_us);
    return {...label,calls:records.length,errors:records.filter(r=>r.status==='error').length,
      wall_us:sum(records,'duration_us'),cpu_us:sum(records,'cpu_us'),
      p95_us:rank95(times),max_us:Math.max(...times)};
  });
  const key=by==='count'?(sample?'samples':'calls'):by;
  items.sort((a,b)=>b[key]-a[key]);
  return {type:s.type,matched_events:rows.length,group_count:items.length,sort:key,items:items.slice(0,limit),
    note:sample?'按 CPU 样本命中统计，不是函数调用次数。':'包含子调用与并发时间，不能把各组耗时相加当作会话时长。'};
}
