import {ensure,integer,nativeLabel,page} from './common.mjs';
export const DEBUG='kind,id,parent_id,start_us,duration_us,cpu_us,tid,library,symbol,status,items,input_bytes,code,result_count,output_bytes,scheme,method,action,api,abi,version';
export const counters='user_us,kernel_us,voluntary_switches,involuntary_switches,minor_faults,major_faults'.split(',');
export const EXTENDED=[DEBUG,...counters].join(',');
export const methods=['GET','POST','PUT','PATCH','DELETE','HEAD'];
export const actions=['CHECK','LIST','DETAIL','UPLOAD','DOWNLOAD','SYNC','COMPUTE','OTHER'];
const abis=['host','armeabi-v7a','arm64-v8a','x86','x86_64','riscv64','other'];
const valid=ok=>ensure(ok,'联调 CSV 字段或调用关系无效。');
function event(r){
  const {kind,library,symbol,status,scheme,method,action,abi,version}=r;
  const blank=(...fields)=>valid(fields.every(f=>r[f]===''));
  const id=integer(r.id),parent_id=integer(r.parent_id),tid=integer(r.tid);
  const start_us=integer(r.start_us),duration_us=integer(r.duration_us);
  const api=integer(r.api);
  valid(id>0&&id<=10000&&parent_id<id&&tid>0&&Number.isSafeInteger(start_us+duration_us));
  valid(['ok','error'].includes(status)&&['native','task','http'].includes(kind));
  valid((api===0||api>=21&&api<=999)&&abis.includes(abi)&&(api===0)===(abi==='host'));
  valid(/^\d{1,5}(\.\d{1,5}){0,3}$/.test(version));
  const row={id,parent_id,kind,start_us,duration_us,tid,status};
  for(const key of ['items','input_bytes','result_count','output_bytes']){
    if(r[key]!==''){row[key]=integer(r[key]);valid(row[key]<=2147483647);}
  }
  if(counters.some(k=>r[k])){
    valid(kind==='native');
    for(const key of counters)row[key]=integer(r[key]);
  }
  if(kind==='native'){
    valid(nativeLabel.test(library)&&library.endsWith('.so')&&nativeLabel.test(symbol));
    valid(/^(0|-?[1-9]\d{0,3})$/.test(r.code)&&(status==='ok')===(r.code==='0'));
    blank('scheme','method','action');
    Object.assign(row,{library,symbol,cpu_us:integer(r.cpu_us),code:+r.code});
  }else{
    blank('library','symbol','cpu_us','items','result_count');
    valid(actions.includes(action));row.action=action;
    if(kind==='task')blank('scheme','method','input_bytes','output_bytes','code');
    else{
      valid(['HTTP','HTTPS'].includes(scheme)&&methods.includes(method));
      const code=integer(r.code);
      valid((code===0||code>=100&&code<=599)&&(status==='error'||code>=200&&code<400));
      Object.assign(row,{scheme,method,code});
    }
  }
  return row;
}
export function decodeDebug(raw){
  valid(raw.length>0&&raw.length<=10000);
  const {api,abi,version}=raw[0];
  valid(raw.every(r=>r.api===api&&r.abi===abi&&r.version===version));
  const rows=raw.map(event).sort((a,b)=>a.id-b.id);
  for(const [i,r] of rows.entries()){
    valid(r.id===i+1);
    const p=r.parent_id?rows[r.parent_id-1]:null;
    if(p)valid(p.kind!=='http'&&p.start_us<=r.start_us&&p.start_us+p.duration_us>=r.start_us+r.duration_us);
    r.root_id=p?p.root_id:r.id;r.depth=p?p.depth+1:0;valid(r.depth<=128);
  }
  rows.sort((a,b)=>a.start_us-b.start_us);
  return {type:'debug',environment:{api:+api,abi,version},rows};
}
function debug(s){
  ensure(s.type==='debug','此工具需要联调 CSV（27 列或旧版 21 列）。');
  return s.rows;
}
export function debugSummary(s){
  const rows=debug(s);
  return {type:s.type,environment:s.environment,events:rows.length,
    kernel_records:rows.filter(r=>r.kernel_us!=null).length,
    roots:rows.filter(r=>!r.parent_id).length,calls:rows.filter(r=>r.kind==='native').length,
    requests:rows.filter(r=>r.kind==='http').length,errors:rows.filter(r=>r.status==='error').length,
    first_us:rows[0].start_us,last_end_us:rows.reduce((t,r)=>Math.max(t,r.start_us+r.duration_us),0),
    note:'报告由应用导出；同根表示任务关联，并不证明某次请求由某个原生函数发起。'};
}
export function debugEvents(s,opts={}){
  const {from_us=0,to_us=Number.MAX_SAFE_INTEGER,errors_only=false,offset=0,limit=30}=opts;
  ensure(from_us<=to_us,'结束时间早于开始时间。');
  const fields=['kind','library','symbol','code','scheme','method','action','tid','root_id'];
  const rows=debug(s).filter(r=>r.start_us>=from_us&&r.start_us<=to_us&&(!errors_only||r.status==='error')&&
    fields.every(k=>opts[k]===undefined||r[k]===opts[k]));
  return page(rows,offset,limit);
}
export function debugChain(s,{id,offset=0,limit=30}){
  const rows=debug(s),byId=new Map(rows.map(r=>[r.id,r]));
  const focus=byId.get(id);ensure(focus,'找不到该事件编号。');
  const path=[];
  for(let row=focus;row;row=byId.get(row.parent_id))path.push(row.id);
  return {root_id:focus.root_id,path:path.reverse(),focus,
    ...page(rows.filter(r=>r.root_id===focus.root_id),offset,limit)};
}
export function httpSummary(s,{offset=0,limit=30}={}){
  const groups=new Map();
  for(const r of debug(s)){
    if(r.kind!=='http')continue;
    const key=[r.scheme,r.method,r.action].join(':');
    if(!groups.has(key))groups.set(key,[]);
    groups.get(key).push(r);
  }
  // Missing byte counters are not zeros. A status of 0 means no recorded response.
  const items=Array.from(groups.values(),rows=>{
    const {scheme,method,action}=rows[0],codes={};
    for(const r of rows)codes[r.code]=(codes[r.code]??0)+1;
    const times=rows.map(r=>r.duration_us).sort((a,b)=>a-b);
    const total=k=>rows.every(r=>r[k]!=null)?rows.reduce((n,r)=>n+r[k],0):null;
    return {scheme,method,action,requests:rows.length,errors:rows.filter(r=>r.status==='error').length,codes,
      sent_bytes:total('input_bytes'),received_bytes:total('output_bytes'),
      p95_us:times[Math.ceil(times.length*.95)-1],max_us:times.at(-1)};
  }).sort((a,b)=>b.p95_us-a.p95_us);
  return page(items,offset,limit);
}

export function kernelEvents(s,{library,symbol,tid,errors_only=false,from_us=0,to_us=Number.MAX_SAFE_INTEGER,
                              sort='kernel_us',offset=0,limit=30}={}){
  ensure(counters.includes(sort)&&from_us<=to_us,'指标或时间范围错误。');
  const rows=debug(s).filter(r=>r.kernel_us!=null&&(!library||library===r.library)&&(!symbol||symbol===r.symbol)&&
      (!tid||r.tid===tid)&&(!errors_only||r.status==='error')&&r.start_us>=from_us&&r.start_us<=to_us);
  rows.sort((a,b)=>b[sort]-a[sort]||a.start_us-b.start_us);
  return {sort,...page(rows,offset,limit),note:'当前线程的区间增量，父子包含，不累加。缺测事件不显示；0 表示计数未变化。'};
}
