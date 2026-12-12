export class TraceError extends Error {}
export function ensure(ok,message){if(!ok)throw new TraceError(message);}
export function integer(v, optional=false){
  if(optional && v==='')return null;
  ensure(/^(0|[1-9]\d*)$/.test(v) && Number.isSafeInteger(+v),'数值无效，须为安全范围内的非负整数。');
  return +v;
}
export const nativeLabel=/^[A-Za-z0-9_][A-Za-z0-9_.:+$~-]{0,119}$/;
export function page(items,offset,limit){
  return {matches:items.length,items:items.slice(offset,offset+limit),next_offset:offset+limit<items.length?offset+limit:null};
}
