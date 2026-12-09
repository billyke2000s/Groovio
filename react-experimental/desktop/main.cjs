const { app, BrowserWindow, session } = require('electron');
const { spawn } = require('node:child_process');
const { randomBytes } = require('node:crypto');
const path = require('node:path');
const fs = require('node:fs');
app.setName('Groovio Experimental');
app.setPath('userData', path.join(app.getPath('appData'), 'Groovio React Experimental'));
let backend, win, origin;
const smoke = process.argv.includes('--ui-smoke-test');
const token = randomBytes(32).toString('hex');
function startBackend() {
  return new Promise((resolve,reject)=>{
    const payload = path.join(process.resourcesPath,'payload');
    backend=spawn(path.join(payload,'runtime','bin','java.exe'),[
      '-Dkotlinx.coroutines.fast.service.loader=false',
      '-cp',path.join(payload,'lib','*'),'com.groovio.windowsfull.ReactBackendKt',
      path.join(payload,'ui')
    ],{windowsHide:true,env:{...process.env,GROOVIO_REACT_TOKEN:token,GROOVIO_VLC_DIR:path.join(payload,'vlc'),GROOVIO_REACT_SMOKE:smoke?'1':'0'},stdio:['pipe','pipe','pipe']});
    let buffer='';
    const timeout=setTimeout(()=>reject(new Error('Groovio native backend did not start')),45000);
    backend.stdout.on('data',chunk=>{
      buffer+=chunk.toString();
      const match=buffer.match(/GROOVIO_READY:(\d+)\r?\n/);
      if(match){clearTimeout(timeout);resolve('http://127.0.0.1:'+match[1]);}
      if(buffer.length>65536)buffer=buffer.slice(-4096);
    });
    backend.stderr.on('data',chunk=>{if(smoke)process.stderr.write(chunk);});
    backend.once('error',e=>{clearTimeout(timeout);reject(e);});
    backend.once('exit',code=>{clearTimeout(timeout);reject(new Error('Native backend exited: '+code));if(win&&!win.isDestroyed())win.close();});
  });
}
app.whenReady().then(async()=>{
  origin=await startBackend();
  const ses=session.fromPartition('persist:groovio-react-experimental');
  ses.webRequest.onBeforeSendHeaders({urls:[origin+'/*']},(details,callback)=>{
    callback({requestHeaders:{...details.requestHeaders,'X-Groovio-Session':token}});
  });
  ses.setPermissionRequestHandler((_wc,_permission,cb)=>cb(false));
  win=new BrowserWindow({width:1440,height:900,minWidth:720,minHeight:550,backgroundColor:'#0F1115',title:'Groovio Experimental',
    show:!smoke,webPreferences:{session:ses,nodeIntegration:false,contextIsolation:true,sandbox:true,webSecurity:true}});
  win.webContents.setWindowOpenHandler(()=>({action:'deny'}));
  win.webContents.on('will-navigate',(event,url)=>{if(new URL(url).origin!==origin)event.preventDefault();});
  await win.loadURL(origin);
  win.setMenuBarVisibility(false);
  if(smoke){
    const deadline=Date.now()+30000;
    let result;
    while(Date.now()<deadline){
      result=await win.webContents.executeJavaScript(`({
        layout:!!document.querySelector('.main-container'),
        navigation:!!document.querySelector('.navbar'),
        content:!!document.querySelector('.Main-section'),
        footer:!!document.querySelector('footer'),
        color:getComputedStyle(document.body).backgroundColor,
        root:document.querySelector('#root')?.childElementCount,
        brand:!!document.querySelector('img[alt="Groovio"][src="/groovio-mark.svg"]'),
        nativeTrack:[...document.querySelectorAll('.home-top-tracks p')].some(p=>p.textContent==='Groovio integration test track')
      })`);
      if(result.layout&&result.navigation&&result.content&&result.footer&&result.brand&&result.nativeTrack&&result.color==='rgb(15, 17, 21)')break;
      await new Promise(r=>setTimeout(r,250));
    }
    if(!result?.layout||!result?.navigation||!result?.content||!result?.footer||!result?.brand||!result?.nativeTrack||result.color!=='rgb(15, 17, 21)')throw new Error('Original React UI not rendered: '+JSON.stringify(result));
    fs.writeFileSync(path.join(app.getPath('userData'),'react-smoke.json'),JSON.stringify(result,null,2));
    const image=await win.webContents.capturePage();
    fs.writeFileSync(path.join(app.getPath('userData'),'react-smoke.png'),image.toPNG());
    app.exit(0);
  }
}).catch(e=>{console.error(e);app.exit(1);});
app.on('window-all-closed',()=>app.quit());
app.on('before-quit',()=>{if(backend&&!backend.killed)backend.kill();});
process.on('exit',()=>{if(backend&&!backend.killed)backend.kill();});
