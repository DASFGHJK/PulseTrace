import {fileURLToPath} from 'node:url';
const config={mcpServers:{pulsetrace:{
  command:process.execPath,args:[fileURLToPath(new URL('./server.mjs',import.meta.url))],
  env:{PULSETRACE_DIR:fileURLToPath(new URL('../data/',import.meta.url)),PULSETRACE_ADB:''}
}}};
console.log(JSON.stringify(config,null,2));
