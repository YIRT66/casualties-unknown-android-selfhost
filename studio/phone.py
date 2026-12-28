from pathlib import Path as P
import subprocess as sp,shutil
a=P('../companion/assets/studio')
a.mkdir(parents=True,exist_ok=True)
s=P('client.js').read_text()
def sub(x,y):
 global s
 assert x in s,x
 s=s.replace(x,y)
def block(x,y,z):
 global s
 i=s.index(x);j=s.index(y,i);s=s[:i]+z+'\n'+s[j:]
block("fetch('./native/",'  for(let i of ids)',"""nativeData(role).then(textures=>{
  const d=pack(setProfile(preset(),role));d.name=role""")
block('function download(data,name)','function scaleCanvas','function download(data,name){mobileDownload(data,name)}')
block('let refreshing','on(\'account\'',"""const api=mobileApi
async function auth(){try{user=await api('me');$('account').textContent=user.name}catch(e){$('account').textContent='登录';user=null}}
function login(){modal('登录账号','<p>登录后可以保存到云端、发布作品和使用 AI 绘制。画室会自动保留当前草稿。</p>'+btn('signIn','arrow-right','返回账号 App 登录','','black')+btn('retryAuth','refresh-cw','重新连接'));on('signIn',()=>{persist();Studio.leave(true)});on('retryAuth',async()=>{let u=await api('me');user=u;$('account').textContent=u.name;close();say('已连接 '+u.name)})}""")
sub("location.origin+location.pathname+'?skin='","'https://furuwu.xyz/skins/?skin='")
sub("btn('dir','folder','导入皮肤文件夹')","btn('localDrafts','folder','本机草稿箱')")
sub("on('dir',()=>$('folder').click())","on('localDrafts',drafts)")
sub('<a href="/">返回未知伤亡主站 ↗</a>','')
sub('<a target="_blank" rel="noopener" href="https://github.com/Bytechey/SkinSync">SkinSync 安装说明 ↗</a>','')
sub('当前浏览器','账号 App');sub('登录主站后','登录账号后');sub('v28','v30');sub('点底部色块快速选色' if False else '单指落笔，双指缩放和平移。','单指落笔，双指缩放和平移。点笔刷大小旁的设置按钮，可切换笔形和锁定透明像素。')
sub('点左侧色块快速选色','点底部色块快速选色。左右滑动工具栏可查看更多画笔，点画布右上角可进入专注模式')
sub("if(mine&&tab==='local'){rows.push({local:true,name:doc.name,author:'本机 · 当前草稿'});cards();return}","if(mine&&tab==='local'){rows.push({local:true,name:doc.name,author:'本机 · 当前草稿'});cards();await drafts();return}")
sub('let restored=false,thread=',"""let sequence=0
const requests=new Map()
let restored=false,thread=""")
s+=P('phone.inc').read_text().replace('let sequence=0\nconst requests=new Map()','')
P('phone-entry.js').write_text(s)
sub('let sequence=0','let tip=0,lockInk=false;let sequence=0')
sub('[1,2,3,4,5,6,8,10,12]', 'Array.from({length:16},(_,i)=>i+1)')
sub(' let c=drag.color',' if(!tipAllows(a-x+k,b-y+k,n,a,b))continue;let c=drag.color')
sub('set(a,b,c);if(mirror)set(part().w-1-a,b,c)', '''const dot=u=>{if(!lockInk||drag.t==='erase'||drag.old[b*part().w+u])set(u,b,c)}
 dot(a);if(mirror)dot(part().w-1-a)''')
sub('Studio.loaded()',P('paint.inc').read_text()+'\nStudio.loaded()')
P('phone-entry.js').write_text(s)
sp.run(['node','-e',"""require('esbuild').buildSync({entryPoints:['phone-entry.js'],bundle:true,minify:true,target:'chrome100',outfile:'../companion/assets/studio/app.js'})"""],check=True)
s=P('public/index.html').read_text().replace('<title>',"""<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; frame-src 'none'; base-uri 'none'; form-action 'none'"><title>""")
block('<a class="brand"','<nav>','<button id="leave" aria-label="返回账号应用"><i data-lucide="undo"></i></button>')
sub('<button id="keys"','<button id="zen" title="专注绘画"><i data-lucide="expand"></i></button><button id="keys"')
sub('<div id="swatches">','<div id="recent"></div><div id="swatches">')
sub('<button id="mobfile">','<button id="draft">草稿</button><button id="mobfile">')
sub('<select id="size"','<button id="penPrefs" title="画笔设置"><i data-lucide="settings-2"></i></button><select id="size"')
sub('安卓版指南','手势指南')
(a/'index.html').write_text(s)
(a/'style.css').write_text(P('public/style.css').read_text()+'\n'+P('phone.css').read_text())
shutil.copy('public/mark.svg',a)

import runpy
runpy.run_path('bundle-studio.py')
