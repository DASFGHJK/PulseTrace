import {constants as flags} from 'node:fs';
import {open, mkdir, readdir, link, unlink, writeFile, lstat} from 'node:fs/promises';
import {createHash,randomUUID} from 'node:crypto';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {decode,ensure,maxBytes,TraceError} from './metrics.mjs';

const adbRun=promisify(execFile);
const demoRoot=fileURLToPath(new URL('../../tests/',import.meta.url));
const examples={'demo-network':'android15.csv','demo-so':'native-selftest.csv',
  'demo-kernel':'kernel-selftest.csv','demo-debug':'../app/src/main/res/raw/debug_example.csv'};
const filePattern=/^[\p{L}\d_][\p{L}\d_.() -]{0,110}\.csv$/u;
export class Sessions {
  constructor(root=process.env.PULSETRACE_DIR || fileURLToPath(new URL('../data/',import.meta.url)),
              adb=process.env.PULSETRACE_ADB) {
    this.root=path.resolve(root);this.adb=adb;
    ensure(!adb||path.isAbsolute(adb),'PULSETRACE_ADB 须为可执行文件绝对路径。');
  }
  async prepare(){
    await mkdir(this.root,{recursive:true,mode:0o700});
    ensure((await lstat(this.root)).isDirectory(),'数据目录不能是符号链接。');
  }
  async list(){
    await this.prepare();
    const names=(await readdir(this.root,{withFileTypes:true})).filter(d=>d.isFile()&&filePattern.test(d.name)).map(d=>d.name).sort();
    return {demo:Object.keys(examples),files:names.slice(0,500),total_files:names.length,usb_enabled:Boolean(this.adb)};
  }
  async read(name){
    const demo=Object.hasOwn(examples,name);
    ensure(demo||filePattern.test(name),'请使用 pulsetrace_list 返回的文件名，不支持路径。');
    if(!demo)await this.prepare();
    const file=demo?path.join(demoRoot,examples[name]):path.join(this.root,name);
    let f;
    try {
      f=await open(file,flags.O_RDONLY|flags.O_NOFOLLOW|flags.O_NONBLOCK);
      const st=await f.stat();
      ensure(st.isFile()&&st.size>0&&st.size<=maxBytes,'文件为空、过大或不是普通文件。');
      const buf=Buffer.alloc(st.size);
      let n=0;
      while(n<buf.length){
        const result=await f.read(buf,n,buf.length-n,n);
        if(!result.bytesRead)throw new TraceError('文件在读取时发生变化。');
        n+=result.bytesRead;
      }
      return decode(buf);
    }catch(e){
      if(e instanceof TraceError)throw e;
      throw new TraceError('无法读取指定会话。检查文件名、权限及数据目录。');
    }finally{await f?.close();}
  }
  async save(bytes,type){
    const session=decode(bytes);
    ensure((['samples','calls'].includes(session.type)?'so':session.type)===type,'文件种类与内容不一致。');
    await this.prepare();
    const hash=createHash('sha256').update(bytes).digest('hex');
    const id='PulseTrace-'+hash.slice(0,24)+'.csv';
    const temp=path.join(this.root,'.tmp-'+randomUUID());
    let duplicate=false;
    try{
      await writeFile(temp,bytes,{flag:'wx',mode:0o600});
      // Publish a complete file in one step, never overwrite a user's export.
      try{await link(temp,path.join(this.root,id));}
      catch(e){
        if(e.code!=='EEXIST')throw e;
        const f=await open(path.join(this.root,id),flags.O_RDONLY|flags.O_NOFOLLOW|flags.O_NONBLOCK);
        try{
          const st=await f.stat();
          ensure(st.isFile()&&st.size===bytes.length&&(await f.readFile()).equals(bytes),'文件名冲突，未覆盖。');
        }finally{await f.close();}
        duplicate=true;
      }
    }finally{await unlink(temp).catch(()=>{});}
    return {session:id,type:session.type,records:session.rows.length,duplicate};
  }
  async importUsb({type,copy=0}){
    ensure(this.adb && ['network','so','debug'].includes(type) && Number.isInteger(copy)&&copy>=0&&copy<=999,
      'USB 导入未配置或参数无效。');
    const base=type==='network'?'PulseTrace':type==='debug'?'PulseTrace-Debug':'PulseTrace-SO';
    const file=base+(copy?' ('+copy+')':'')+'.csv';
    let bytes;
    try{
      // Only the three public export names are accepted; no caller-supplied command or path.
      const r=await adbRun(this.adb,['-d','exec-out',"cat '/sdcard/Download/"+file+"'"],
        {encoding:'buffer',timeout:15000,maxBuffer:maxBytes,windowsHide:true});
      bytes=r.stdout;
    }catch{throw new TraceError('请连接且只连接一台已授权的 USB 手机，并检查导出文件是否存在。');}
    ensure(bytes.length>0 && !bytes.subarray(0,24).toString().includes('cat:'),'未找到下载目录中的流迹导出文件。');
    return this.save(bytes,type);
  }
}
