import {ids,sizes,profiles,upgrade,setProfile,validSize,androidZip,profileOptions,infer} from './android'
import {createIcons,Smartphone,Menu,House,CloudUpload,Cloud,Download,Undo2,Redo2,FlipHorizontal2,FlipHorizontal,Grid3x3,Contrast,Minus,Plus,Maximize,Expand,ArrowLeftRight,RefreshCw,Copy,Layers2,Keyboard,X,Pencil,Eraser,PaintBucket,Pipette,Slash,Square,Circle,SquareDashed,Hand,Move,Sun,Replace,Eye,EyeOff,Trash2,ChevronUp,ChevronDown,FolderOpen,FilePlus2,History,Image,Package,FileJson,Upload,Globe,Scissors,Clipboard,RotateCcw,Sparkles,ArrowUpRight,Ellipsis,Save,BookOpen,Heart,Lock,Folder,Undo,ArrowRight,Settings2} from 'lucide'
import {zipSync,unzipSync} from 'fflate'
import {preset,portrait,canvas,layer,blank,bmp,hex,rgba,flat,names,files,pack,unpack} from './art'
const icons={Smartphone,Menu,House,CloudUpload,Cloud,Download,Undo2,Redo2,FlipHorizontal2,FlipHorizontal,Grid3x3,Contrast,Minus,Plus,Maximize,Expand,ArrowLeftRight,RefreshCw,Copy,Layers2,Keyboard,X,Pencil,Eraser,PaintBucket,Pipette,Slash,Square,Circle,SquareDashed,Hand,Move,Sun,Replace,Eye,EyeOff,Trash2,ChevronUp,ChevronDown,FolderOpen,FilePlus2,History,Image,Package,FileJson,Upload,Globe,Scissors,Clipboard,RotateCcw,Sparkles,ArrowUpRight,Ellipsis,Save,BookOpen,Heart,Lock,Folder,Undo,ArrowRight,Settings2}
const $=s=>document.getElementById(s),all=s=>[...document.querySelectorAll(s)],ic=n=>'<i data-lucide="'+n+'"></i>',renderIcons=()=>createIcons({icons}),esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))
const btn=(id,icon,label='',title=label,cls='')=>`<button id="${id}" class="${cls}" title="${esc(title)}" aria-label="${esc(title)}">${ic(icon)}${label}</button>`
let toastTimer
function say(s){clearTimeout(toastTimer);$('toast').textContent=s;$('toast').className='show';toastTimer=setTimeout(()=>$('toast').className='',3200)}
function modal(title,html){$('title').textContent=title;$('body').innerHTML=html+'<div id="err" class="error" role="alert"></div>';renderIcons();if(!$('modal').open)$('modal').showModal()}
function close(){$('modal').close()}
function err(e){if($('modal').open&&$('err'))$('err').textContent=e.message||e;else say(e.message||e)}
function on(k,f){$(k).onclick=async e=>{try{await f(e)}catch(e){err(e)}}}
on('close',close);$('modal').onclick=e=>{if(e.target===$('modal')&&!e.target.getBoundingClientRect().toJSON)close()}
const tools=[['pen','pencil','铅笔','B'],['erase','eraser','橡皮擦','E'],['fill','paint-bucket','油漆桶','G'],['pick','pipette','吸管','I'],['replace','replace','同色替换','R'],['shade','sun','提亮 / 右键压暗','D'],['line','slash','直线','L'],['rect','square','矩形 / Shift 实心','U'],['oval','circle','椭圆 / Shift 实心','O'],['select','square-dashed','选区','M'],['move','move','移动选区或整层','V'],['pan','hand','平移','H']]
const groups=[['头部',[0,55,1,2,3,4,5,6,7,8,24]],['表情',Array.from({length:15},(_,i)=>9+i)],['身体',Array.from({length:10},(_,i)=>25+i)],['伤势面板',Array.from({length:20},(_,i)=>35+i)]]
const stage=$('stage'),paint=$('paint'),ctx=paint.getContext('2d'),cacheKey='furuwu.studio.v1'
let doc=setProfile(preset(),'Orange'),index=0,li=0,group=0,tool='pen',face=9,flip=false,mirror=false,grid=false,background=0,unit=14,zoom=1,dx=0,dy=0,drag=null,sel=null,clip=null,hist=[],future=[],cloudId=null,rev=0,owner=null,user=null,view='edit',dirty=false,saveTimer,version=0,space=false
const part=()=>doc.parts[index],curr=()=>part().layers[li],ink=()=>rgba($('color').value),copy=o=>structuredClone(o)
const normName=()=>($('name').value.trim()||'未命名皮肤').slice(0,36)
function validate(d){
 if(![1,2].includes(d?.version)||typeof d.name!=='string'||d.name.length>36||!Array.isArray(d.parts)||d.parts.length!==(d.version===1?55:files.length))throw Error('不是有效的拾色工程')
 d.parts.forEach((p,i)=>{if(p.path!==files[i][0]||!validSize(i,p.w,p.h)||!Array.isArray(p.layers)||!p.layers.length||p.layers.length>12)throw Error('部件或图层不兼容')
 for(let l of p.layers)if(typeof l.name!=='string'||l.name.length>36||typeof l.on!=='boolean'||typeof l.px!=='string'||l.px.length>p.w*p.h*6||atob(l.px).length!==p.w*p.h*4)throw Error('图层格式不符')})
 return upgrade(unpack(d))
}
const nativeRoles=profiles.filter(v=>v!=='Default'),cache=new Map()
async function nativeSkin(role){
 if(!nativeRoles.includes(role))throw Error('未知角色')
 if(!cache.has(role))cache.set(role,fetch('./native/'+role+'.json').then(async r=>{
  if(!r.ok)throw Error('原生素材未安装，可新建空白工程')
  const textures=await r.json(),d=pack(setProfile(preset(),role));d.name=role
  for(let i of ids)d.parts[i].layers=[{name:'原生底稿',on:true,px:textures[i]}]
  return validate(d)
 }).catch(e=>{cache.delete(role);throw e}))
 return copy(await cache.get(role))
}
let restored=false,thread=crypto.randomUUID()
try{const v=JSON.parse(localStorage.getItem(cacheKey));if(v){
 if(!v.id&&!v.dirty&&v.doc.version===1&&v.doc.name==='赤焰信使'){localStorage.setItem(cacheKey+'.legacy',JSON.stringify(v));throw Error()}
 thread=v.thread||thread;doc=validate(v.doc);cloudId=v.id;rev=v.rev||0;owner=v.owner;dirty=v.dirty;restored=true}}catch{}
function persist(){try{localStorage.setItem(cacheKey,JSON.stringify({thread,doc:pack(doc),id:cloudId,owner,rev,dirty}));$('saveState').textContent=dirty?'已存本机':cloudId?'云端已保存':'本地草稿'}catch{$('saveState').textContent='本机空间不足';say('本机空间不足，请导出工程备份')}}
function changed(){dirty=true;version++;clearTimeout(saveTimer);saveTimer=setTimeout(persist,300);$('saveState').textContent='正在保存'}
window.addEventListener('pagehide',persist)
function setTitle(){ $('name').value=doc.name;$('name').style.width=Math.min(235,Math.max(80,Array.from(doc.name).length*16+19))+'px'}
$('name').oninput=()=>{doc.name=normName();changed()};$('name').onchange=setTitle
function start(d,id=null,v=0){thread=id||crypto.randomUUID();doc=upgrade(d);cloudId=id;rev=v;owner=id?user?.id:null;version++;index=li=group=0;face=9;flip=false;sel=null;hist=[];future=[];dirty=false;setTitle();close();page('edit');fit();refresh();persist()}
function protect(){return !dirty||confirm('当前工程只有本机草稿。打开其他作品会替换它，确定继续吗？建议先保存到云端或导出工程。')}
function snap(){return {i:index,l:li,p:copy(part())}}
function checkpoint(){hist.push(snap());if(hist.length>100)hist.shift();future=[]}
function undo(back){let a=back?hist:future,b=back?future:hist;if(!a.length)return;let s=a.pop();let other=index!==s.i;index=s.i;li=Math.min(li,part().layers.length-1);b.push(snap());doc.parts[index]=s.p;li=s.l;sel=null;group=groups.findIndex(g=>g[1].includes(index));if(other)fit();refresh();changed()}
on('undo',()=>undo(true));on('redo',()=>undo(false))
function setTool(id){tool=id;all('[data-tool]').forEach(b=>b.classList.toggle('active',b.dataset.tool===id));$('toolname').textContent=tools.find(t=>t[0]===id)[2].split(' /')[0];paint.style.cursor=id==='pan'?'grab':id==='move'?'move':'crosshair'}
$('tools').innerHTML=tools.map(([id,icon,name,k],i)=>([6,9].includes(i)?'<hr>':'')+`<button data-tool="${id}" title="${name} (${k})" aria-label="${name}">${ic(icon)}</button>`).join('')+'<hr><button id="ink" class="ink" title="前景色"></button>'
all('[data-tool]').forEach(b=>b.onclick=()=>setTool(b.dataset.tool))
$('size').innerHTML=[1,2,3,4,5,6,8,10,12].map(n=>`<option value="${n}">${n} px</option>`).join('')
const colors='19191c 474749 77777b a4a4aa c7c7c9 e7e7e8 f5f5f4 ffffff 722b39 ac3839 e6554a e86731 ff9947 ffd18b fff0cf 56343a 215651 27856a 67b687 86d9cd 4197c7 3965ba 7856aa e586b7'.split(' ')
let palette=colors.slice(),custom=[],altPalette=false
function swatches(){let a=[...new Set([...custom,...palette])].slice(0,32);$('swatches').innerHTML=a.map(k=>`<button data-ink="#${k}" title="#${k}" style="background:#${k}" class="${$('color').value==='#'+k?'selected':''}"></button>`).join('');all('[data-ink]').forEach(b=>{b.onclick=()=>color(b.dataset.ink);b.oncontextmenu=e=>{e.preventDefault();$('back').value=b.dataset.ink}})}
function color(v){$('color').value=v;$('ink').style.background=v;$('hex').value=v.toUpperCase();swatches()}
$('color').oninput=e=>color(e.target.value);$('hex').onchange=e=>{let k=e.target.value.replace('#','');color(/^[a-f0-9]{6}$/i.test(k)?'#'+k:$('color').value)}
on('ink',()=>{if(innerWidth<=850)panel('palette');else $('color').click()});on('pick',()=>{custom=[$('color').value.slice(1),...custom].slice(0,8);swatches();say('已加入色板')})
on('swap',()=>{let a=$('back').value;$('back').value=$('color').value;color(a)})
on('paletteSwitch',()=>{altPalette=!altPalette;palette=altPalette?[...new Set(flat(part()).filter(Boolean).map(n=>hex(n).slice(1))),...colors].slice(0,24):colors;swatches();say(altPalette?'当前部件用色':'基础色板')})
function fit(){zoom=1;dx=dy=0;draw()}
function draw(){
 const p=part(),w=p.w,h=p.h,base=Math.max(1,Math.floor(Math.min((stage.clientWidth-52)/w,(stage.clientHeight-72)/h)))
 unit=Math.max(1,Math.min(70,Math.round(base*zoom)))
 const W=w*unit,H=h*unit;paint.width=W;paint.height=H
 dx=Math.min((stage.clientWidth+W)/2-25,Math.max(dx,25-(stage.clientWidth+W)/2));dy=Math.min((stage.clientHeight+H)/2-25,Math.max(dy,25-(stage.clientHeight+H)/2))
 paint.style.left=Math.round((stage.clientWidth-W)/2+dx)+'px';paint.style.top=Math.round((stage.clientHeight-H)/2+dy)+'px'
 ctx.imageSmoothingEnabled=false
 ctx.fillStyle=['#fff','#303030','#ffffff','#c6d5e8'][background];ctx.fillRect(0,0,W,H)
 if(!background){ctx.fillStyle='#efefef';let s=unit>=9?unit:unit*2;for(let y=0;y<H;y+=s)for(let x=y/s%2*s;x<W;x+=2*s)ctx.fillRect(x,y,s,s)}
 if(index>=9&&index<=23){ctx.globalAlpha=.35;ctx.drawImage(bmp(doc.parts[55]&&flat(doc.parts[55]).some(Boolean)?doc.parts[55]:doc.parts[0]),0,0,W,H);ctx.globalAlpha=1}
 ctx.drawImage(bmp(p),0,0,W,H)
 if((index<9||index===55)&&showEyes){const f=doc.parts[face];ctx.drawImage(bmp(f),Math.round((w-f.w)*unit/2),Math.round((h-f.h)*unit/2),f.w*unit,f.h*unit)}
 if(grid&&unit>=4){ctx.fillStyle='#17171724';for(let x=0;x<W;x+=unit)ctx.fillRect(x,0,1,H);for(let y=0;y<H;y+=unit)ctx.fillRect(0,y,W,1)}
 if(sel){ctx.lineWidth=2;ctx.strokeStyle='#fff';ctx.strokeRect(sel.x*unit,sel.y*unit,sel.w*unit,sel.h*unit);ctx.setLineDash([5,4]);ctx.strokeStyle='#111';ctx.strokeRect(sel.x*unit,sel.y*unit,sel.w*unit,sel.h*unit);ctx.setLineDash([])}
 $('scale').textContent=Math.round(zoom*100)+'%';$('partName').textContent=names[index];$('dimensions').textContent=w+' × '+h+' px'
}
function magnify(delta){zoom=Math.max(.25,Math.min(8,Math.round(zoom*delta*100)/100));draw()}
on('scale',fit);on('fit',fit);on('plus',()=>magnify(1.25));on('minus',()=>magnify(.8))
on('grid',()=>{$('grid').classList.toggle('active',grid=!grid);draw()});on('mirror',()=>{$('mirror').classList.toggle('active',mirror=!mirror);say(mirror?'左右对称已开启':'已关闭对称')});on('bg',()=>{background=(background+1)%4;draw()})
stage.onwheel=e=>{e.preventDefault();magnify(e.deltaY<0?1.2:1/1.2)}
new ResizeObserver(()=>{if(view==='edit')draw()}).observe(stage)
function preview(){let c=portrait(doc,face,flip,index);$('model').replaceChildren(c)}
$('expression').innerHTML=groups[1][1].map(i=>`<option value="${i}">${names[i]}</option>`).join('')
$('expression').onchange=e=>{face=+e.target.value;preview()}
on('flip',()=>{flip=!flip;preview()});on('large',()=>{modal('角色预览','<div id="full"></div><small>按部件拼合的参考姿势，游戏内位置可能因模组而异。</small>'+btn('portrait','download','下载整身预览 PNG'));$('full').append(portrait(doc,face,flip));on('portrait',()=>download(scaleCanvas(portrait(doc,face,flip),6).toDataURL(),doc.name+'-预览.png'))})
function selectPart(i){index=i;li=part().layers.length-1;sel=null;if(i>=9&&i<=23)face=i;fit();refresh()}
function partsUI(){
 $('categories').innerHTML=groups.map(([n],i)=>`<button class="${group===i?'active':''}" data-g="${i}">${n}</button>`).join('')+'<span class="grow"></span>'+(index<9||index===55?btn('eyes',showEyes?'eye':'eye-off','','叠加表情参考，不会写入头部 PNG'):'')+btn('prev','chevron-up','','上一排')+btn('next','chevron-down','','下一排')
 if($('eyes'))on('eyes',()=>{showEyes=!showEyes;refresh();say(showEyes?'已叠加表情参考，切换到「表情」可编辑':'已隐藏表情参考')})
 all('[data-g]').forEach(b=>b.onclick=()=>{group=+b.dataset.g;selectPart(groups[group][1][0]);$('strip').scrollLeft=0})
 $('prev').style.transform=$('next').style.transform='rotate(-90deg)';on('prev',()=>$('strip').scrollBy({left:-250,behavior:'smooth'}));on('next',()=>$('strip').scrollBy({left:250,behavior:'smooth'}))
 let x=$('strip').scrollLeft;$('strip').replaceChildren()
 for(let i of groups[group][1]){let b=document.createElement('button');b.title=doc.parts[i].path;b.className=i===index?'active':'';b.onclick=()=>selectPart(i);let p=doc.parts[i],c=bmp(p);if(i>=9&&i<=23){let t=bmp(doc.parts[55]&&flat(doc.parts[55]).some(Boolean)?doc.parts[55]:doc.parts[0]);t.getContext('2d').drawImage(c,0,0,t.width,t.height);c=t}b.append(c,names[i]);$('strip').append(b)}
 $('strip').scrollLeft=x
}
function layersUI(){
 let l=part().layers;$('layerList').replaceChildren()
 for(let i=l.length-1;i>=0;i--){let r=document.createElement('div');r.className='lrow'+(li===i?' selected':'');r.innerHTML=`<button title="显示或隐藏">${ic(l[i].on?'eye':'eye-off')}</button><span title="双击重命名">${esc(l[i].name)}</span><button title="上移">${ic('chevron-up')}</button><button title="下移">${ic('chevron-down')}</button><button title="删除">${ic('trash-2')}</button>`
 r.insertBefore(bmp(part(),l[i].px),r.children[1]);r.onclick=()=>{li=i;layersUI();renderIcons()};r.querySelector('span').ondblclick=()=>{let n=prompt('图层名称',l[i].name);if(n)mutate(()=>l[i].name=n.slice(0,32))}
 r.querySelectorAll('button').forEach((b,j)=>{b.disabled=j===1&&i===l.length-1||j===2&&i===0;b.onclick=e=>{e.stopPropagation();if(j===3&&!confirm('删除该图层？可以撤销。'))return;mutate(()=>{li=i;if(j===0)l[i].on=!l[i].on;else if(j===3){if(l.length===1)l[0].px.fill(0);else l.splice(i,1);li=Math.min(i,l.length-1)}else{li=i+(j===1?1:-1);[l[i],l[li]]=[l[li],l[i]]}})}});$('layerList').append(r)}
 $('merge').disabled=li===0;$('add').disabled=$('dup').disabled=l.length>=12
}
function refresh(){draw();preview();partsUI();layersUI();$('undo').disabled=!hist.length;$('redo').disabled=!future.length;$('expression').value=face;renderIcons()}
function mutate(fn){checkpoint();fn();changed();refresh()}
function addLayer(l){if(part().layers.length>=12)throw Error('单个部件最多 12 层');mutate(()=>{part().layers.push(l);li=part().layers.length-1})}
on('add',()=>addLayer(layer('图层 '+(part().layers.length+1),blank(part().w,part().h))))
on('dup',()=>addLayer({...copy(curr()),name:curr().name.slice(0,28)+' 副本'}))
on('merge',()=>mutate(()=>{let p=part();p.layers.splice(li-1,2,layer(p.layers[li-1].name,flat({...p,layers:p.layers.slice(li-1,li+1)})));li--}))

function pt(e){let r=paint.getBoundingClientRect();return [Math.floor((e.clientX-r.left)/unit),Math.floor((e.clientY-r.top)/unit)]}
function inside(x,y){return x>=0&&y>=0&&x<part().w&&y<part().h}
function allows(x,y){return inside(x,y)&&(!sel||x>=sel.x&&x<sel.x+sel.w&&y>=sel.y&&y<sel.y+sel.h)}
function rect(x,y,u,v){return {x:Math.min(x,u),y:Math.min(y,v),w:Math.abs(x-u)+1,h:Math.abs(y-v)+1}}
function line(x,y,u,v,dot){let n=Math.max(Math.abs(u-x),Math.abs(v-y));for(let i=0;i<=n;i++)dot(Math.round(x+(u-x)*i/(n||1)),Math.round(y+(v-y)*i/(n||1)))}
function set(x,y,c){if(allows(x,y))curr().px[y*part().w+x]=c}
function brush(x,y){
 let n=+$('size').value,k=Math.floor(n/2)
 for(let a=x-k;a<x-k+n;a++)for(let b=y-k;b<y-k+n;b++){
 let c=drag.color
 if(drag.t==='shade'){let v=drag.old[b*part().w+a];if(!v)continue;c=rgba(hex(v).slice(1).match(/../g).map(z=>Math.max(0,Math.min(255,parseInt(z,16)+(drag.right?-18:18))).toString(16).padStart(2,'0')).join(''))}
 set(a,b,c);if(mirror)set(part().w-1-a,b,c)}
}
function flood(x,y){let w=part().w,q=[[x,y]],t=curr().px[y*w+x],v=drag.color;if(t===v)return
 while(q.length){let [a,b]=q.pop();if(!allows(a,b)||curr().px[b*w+a]!==t)continue;set(a,b,v);q.push([a+1,b],[a-1,b],[a,b+1],[a,b-1])}}
function each(s,fn){for(let y=s.y;y<s.y+s.h;y++)for(let x=s.x;x<s.x+s.w;x++)fn(x,y)}
function area(){return sel||{x:0,y:0,w:part().w,h:part().h}}
function stroke(x,y,e){
 const d=drag,{t,x:a,y:b}=d
 if(t==='pan'){dx=d.dx+e.clientX-d.sx;dy=d.dy+e.clientY-d.sy;draw();return}
 x=Math.max(0,Math.min(part().w-1,x));y=Math.max(0,Math.min(part().h-1,y))
 if(t==='select')sel=rect(a,b,x,y)
 else if(t==='move'){let u=x-a,v=y-b;curr().px=d.old.slice();let w=part().w;each(d.area,(i,j)=>curr().px[j*w+i]=0);each(d.area,(i,j)=>{if(inside(i+u,j+v)&&d.old[j*w+i])curr().px[(j+v)*w+i+u]=d.old[j*w+i]});if(d.sub)sel=rect(Math.max(0,Math.min(w-1,d.area.x+u)),Math.max(0,Math.min(part().h-1,d.area.y+v)),Math.max(0,Math.min(w-1,d.area.x+d.area.w-1+u)),Math.max(0,Math.min(part().h-1,d.area.y+d.area.h-1+v)))}
 else if(t==='fill'){flood(a,b);if(mirror)flood(part().w-1-a,b)}
 else if(t==='replace'){let v=d.old[b*part().w+a];each(area(),(i,j)=>{if(d.old[j*part().w+i]===v)set(i,j,d.color)})}
 else if(['rect','line','oval'].includes(t)){
 curr().px=d.old.slice()
 if(t==='line')line(a,b,x,y,brush)
 else if(t==='rect'){if(e.shiftKey||d.solid)each(rect(a,b,x,y),brush);else{line(a,b,x,b,brush);line(x,b,x,y,brush);line(x,y,a,y,brush);line(a,y,a,b,brush)}}
 else {let cx=(a+x)/2,cy=(b+y)/2,rx=Math.abs(x-a)/2,ry=Math.abs(y-b)/2;for(let i=0;i<360;i++){let r=i*Math.PI/180,u=Math.round(cx+rx*Math.cos(r)),v=Math.round(cy+ry*Math.sin(r));if(e.shiftKey||d.solid)line(Math.round(cx),v,u,v,brush);else brush(u,v)}}
 }else line(d.lx,d.ly,x,y,brush)
 d.lx=x;d.ly=y;draw();preview()
}
stage.oncontextmenu=e=>e.preventDefault()
stage.onpointerdown=e=>{
 if(drag||e.target.closest('button'))return
 const [x,y]=pt(e),t=space||e.button===1?'pan':e.altKey?'pick':tool
 if(!inside(x,y)&&t!=='pan'){sel=null;draw();return}
 if(t==='pick'){let v=flat(part())[y*part().w+x];if(v)color(hex(v));return}
 if(!curr().on&&!['pan','select'].includes(t))return say('当前图层已隐藏，请先显示图层')
 stage.setPointerCapture(e.pointerId)
 const futureBefore=future;if(!['select','pan'].includes(t))checkpoint()
 drag={futureBefore,t,x,y,lx:x,ly:y,id:e.pointerId,old:curr().px.slice(),right:e.button===2,color:t==='erase'?0:e.button===2?rgba($('back').value):ink(),dx,dy,sx:e.clientX,sy:e.clientY,area:area(),sub:!!sel,solid:solid}
 stroke(x,y,e)
}
let solid=false,showEyes=true
stage.onpointermove=e=>{let [x,y]=pt(e);$('coord').textContent=inside(x,y)?'X '+x+'　Y '+y:'X —　Y —';if(drag?.id===e.pointerId&&!['fill','replace'].includes(drag.t))stroke(x,y,e)}
stage.onlostpointercapture=stage.onpointerup=stage.onpointercancel=e=>{if(drag?.id!==e.pointerId)return;let t=drag.t;drag=null;if(!['pan','select'].includes(t)){changed();refresh()}else if(t==='select')say('已选中 '+sel.w+' × '+sel.h+' 像素 · 切换移动工具可拖动')}
function copySel(cut){let r=area(),px=[];each(r,(x,y)=>px.push(curr().px[y*part().w+x]));clip={...r,px};if(cut)clearSel();say('已复制像素')}
function clearSel(){mutate(()=>each(area(),(x,y)=>set(x,y,0)))}
function paste(){if(!clip)return say('请先复制选区');let r=sel||clip;mutate(()=>{clip.px.forEach((v,i)=>{let x=r.x+i%clip.w,y=r.y+Math.floor(i/clip.w);if(v&&inside(x,y))curr().px[y*part().w+x]=v})})}
function transform(horizontal){let s=area(),p=curr().px.slice();mutate(()=>each(s,(x,y)=>set(x,y,p[(horizontal?y:2*s.y+s.h-1-y)*part().w+(horizontal?2*s.x+s.w-1-x:x)])))}
function commands(){
 modal('编辑与快捷键',btn('copyArea','copy','复制选区','复制')+btn('cut','scissors','剪切选区')+btn('paste','clipboard','粘贴像素')+btn('clear','trash-2','清空选区或当前图层')+btn('cancelSel','square-dashed','取消选区')+btn('horizontal','flip-horizontal','水平翻转')+btn('vertical','flip-horizontal-2','垂直翻转')+btn('solid','square',(solid?'取消':'开启')+'实心形状')+'<small>Ctrl + Z / Y 撤销与重做　·　Ctrl + S 云端保存<br>空格拖动画布　·　Alt 取色　·　X 交换颜色<br>Shift 绘制实心形状　·　Esc 取消选区<br>'+tools.map(t=>t[3]+' '+t[2].split(' /')[0]).join('　')+'</small>')
 Object.entries({copyArea:()=>copySel(false),cut:()=>copySel(true),paste,clear:clearSel,cancelSel:()=>{sel=null;draw()},horizontal:()=>transform(true),vertical:()=>transform(false),solid:()=>solid=!solid}).forEach(([k,f])=>on(k,()=>{close();f()}))
}
on('keys',commands)
window.onkeydown=e=>{
 if($('modal').open||view!=='edit'||drag||/INPUT|TEXTAREA|SELECT/.test(e.target.tagName))return
 let k=e.key.toLowerCase()
 if(e.ctrlKey||e.metaKey){let f={s:()=>saveCloud(),z:()=>undo(!e.shiftKey),y:()=>undo(false),c:()=>copySel(false),x:()=>copySel(true),v:paste,a:()=>{sel={x:0,y:0,w:part().w,h:part().h};draw()}}[k];if(f){e.preventDefault();Promise.resolve(f()).catch(err)};return}
 if(k===' '){space=true;e.preventDefault()}if(k==='escape'){sel=null;draw()}if(k==='delete')clearSel();if(k==='x')$('swap').click()
 const t=tools.find(t=>t[3].toLowerCase()===k);if(t)setTool(t[0])
}
window.onkeyup=e=>{if(e.key===' ')space=false};window.onblur=()=>space=false
function panel(k){let a=document.querySelector('.inspect'),s=document.querySelector('.'+k),off=a.classList.contains('open')&&s.classList.contains('shown');a.classList.toggle('open',!off);all('.inspect section').forEach(b=>b.classList.toggle('shown',b===s))}
all('[data-panel]').forEach(b=>b.onclick=()=>panel(b.dataset.panel))
stage.addEventListener('pointerdown',()=>document.querySelector('.inspect').classList.remove('open'))
function download(data,name){let a=document.createElement('a');a.download=name.replace(/[\\/:*?"<>|]/g,'_');a.href=typeof data==='string'?data:URL.createObjectURL(data);a.click();if(typeof data!=='string')setTimeout(()=>URL.revokeObjectURL(a.href),6000)}
function scaleCanvas(c,n){let t=canvas(c.width*n,c.height*n),g=t.getContext('2d');g.imageSmoothingEnabled=false;g.drawImage(c,0,0,t.width,t.height);return t}
function png(c){return Uint8Array.from(atob(c.toDataURL().split(',')[1]),c=>c.charCodeAt(0))}
function backup(){download(new Blob([JSON.stringify(pack(doc))],{type:'application/json'}),doc.name+'.furuwu')}
function zip(d){let entries={};for(let p of d.parts){let a=flat(p);if(a.some(Boolean))entries[p.path]=png(bmp(p,a))}
 if(!Object.keys(entries).length)throw Error('工程为空，请先绘制部件')
 download(new Blob([zipSync(entries)],{type:'application/zip'}),d.name+'.zip')}
function exportMenu(){modal('导出作品',btn('apkzip','download','安卓移植版 · 皮肤包 ZIP','安卓移植版','black')+'<small>适用于 6.7.2 v28。下载并解压，在游戏设置里选择皮肤目录。</small>'+btn('zip','package','桌面模组 · 游戏皮肤包 ZIP')+'<small>仅供桌面模组使用，按 Experiment 部件原名导出可见图层。将压缩包解压到 CustomSprites / 皮肤名 / 下，保留 Head、Body 目录。空部件不导出。</small>'+btn('one','image','当前部件 PNG · 原始尺寸')+btn('fullPng','download','整身预览 PNG · 600 × 600')+btn('backUp','file-json','分层工程备份 .furuwu')+'<small>再次导入工程可恢复全部图层、透明像素和隐藏状态。</small>')
 on('apkzip',()=>androidExport(doc));on('zip',()=>zip(doc));on('one',()=>download(bmp(part()).toDataURL(),part().path.split('/').pop()));on('fullPng',()=>download(scaleCanvas(portrait(doc,face,flip),6).toDataURL(),doc.name+'-预览.png'));on('backUp',backup)}
on('export',exportMenu)
function menu(){modal('作品与文件',btn('newMobile','file-plus-2','新建手机版皮肤')+btn('new','file-plus-2','新建桌面版空白皮肤')+btn('samples','book-open','从模板开始')+btn('import','folder-open','导入 ZIP、PNG 或分层工程')+btn('dir','folder','导入皮肤文件夹')+btn('edittools','settings-2','选区、翻转与快捷键')+btn('saveas','copy','另存为新云端作品')+btn('versions','history','查看云端历史版本')+btn('publish','globe','发布到公开皮肤库')+btn('about','book-open','格式说明与帮助')+'<a href="/">返回未知伤亡主站 ↗</a>')
 on('newMobile',mobileNew);on('new',()=>{if(protect())start(preset())});on('samples',()=>{close();page('gallery','samples')});on('import',()=>$('file').click());on('dir',()=>$('folder').click());on('saveas',()=>{close();return saveCloud(true)});on('versions',()=>versions(cloudId));on('edittools',commands);on('publish',publish)
 on('about',()=>modal('使用帮助','<p>安卓移植版 6.7.2 v28 使用 24 张头部和 10 张身体贴图。画室共 56 个槽位，可独立编辑正面头部。每个部件最多 12 层。眼睛编辑时会显示半透明头部作参考，导出不含参考底图。</p><p>单张 PNG 导入为当前部件的新图层，ZIP 或目录按文件夹与文件名匹配，陌生文件、额外配件与其他编辑器的 save.json 不会写入游戏包。保留原包以免丢失扩展数据。</p><p>草稿自动存于当前浏览器。登录主站后可手动保存到云端，保留最近 20 个版本。发布后，其他人可查看、下载并基于公开副本创作。</p><a target="_blank" rel="noopener" href="https://github.com/Bytechey/SkinSync">SkinSync 安装说明 ↗</a>'))
}
on('menu',menu);on('mobfile',menu)
async function readPNG(bytes,p){
 if(bytes.length>1024*1024||bytes.length<24||bytes[0]!==137||bytes[1]!==80)throw Error('无效或过大的 PNG')
 let dv=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength)
 if(dv.getUint32(16)>2048||dv.getUint32(20)>2048)throw Error('PNG 最大尺寸为 2048 × 2048')
 let img=await createImageBitmap(new Blob([bytes],{type:'image/png'})),c=canvas(p.w,p.h),g=c.getContext('2d');g.imageSmoothingEnabled=false;g.drawImage(img,0,0,p.w,p.h);let scaled=img.width!==p.w||img.height!==p.h;img.close()
 let v=new DataView(g.getImageData(0,0,p.w,p.h).data.buffer)
 return {px:Array.from({length:p.w*p.h},(_,i)=>v.getUint32(i*4)),scaled}
}
async function importFiles(list,folder){
 const f=list[0];if(!f)return
 if(f.size>12*1024*1024||list.length>600)throw Error('导入文件过大')
 let read=async a=>new Uint8Array(await a.arrayBuffer())
 if(!folder&&/\.png$/i.test(f.name)){let {px,scaled}=await readPNG(await read(f),part());if(scaled&&!confirm('图片尺寸不同，按最近邻缩放至当前部件？'))return;addLayer(layer('导入图片',px));close();return}
 if(!protect())return
 if(!folder&&/\.(json|furuwu)$/i.test(f.name)){let d=validate(JSON.parse(await f.text()));start(d);changed();return}
 let data={},total=0
 if(folder){for(let a of list){if(!/\.png$/i.test(a.name))continue;total+=a.size;if(total>12582912)throw Error('目录中的 PNG 超过 12 MB');data[a.webkitRelativePath]=await read(a)}}
 else{data=unzipSync(await read(f),{filter:x=>{if(!/\.png$/i.test(x.name))return false;total+=x.originalSize;if(total>12582912||x.originalSize>1048576)throw Error('解压后的图片过大');return true}})}
 let d=preset(),count=0,scaled=0
 for(let [idx,p] of d.parts.entries()){let key=Object.keys(data).find(k=>('/'+k.replaceAll('\\','/').toLowerCase()).endsWith('/'+p.path.toLowerCase()));if(!key)key=Object.keys(data).find(k=>k.split(/[\\/]/).pop().toLowerCase()===p.path.split('/').pop().toLowerCase());if(key){let buf=data[key];if(buf.length<24)throw Error('PNG 文件不完整');let dv=new DataView(buf.buffer,buf.byteOffset,buf.byteLength),w=dv.getUint32(16),h=dv.getUint32(20);if(validSize(idx,w,h)){p.w=w;p.h=h}let r=await readPNG(buf,p);p.layers[0].px=r.px;count++;if(r.scaled)scaled++}}
 if(!count)throw Error('未找到匹配的 Head / Body / WoundView 贴图')
 if(!confirm(`匹配到 ${count} 个部件，其中 ${scaled} 个需要缩放。未匹配的文件不会写入工程。继续吗？`))return
 d.name=(folder?f.webkitRelativePath.split('/')[0]:f.name.replace(/\.zip$/i,'')).slice(0,36);start(d);changed();say('已导入 '+count+' 个部件')
}
for(let k of ['file','folder'])$(k).onchange=async e=>{try{await importFiles([...e.target.files],k==='folder')}catch(e){err(e)}finally{$(k).value=''}}

let refreshing
async function api(path,method='GET',data,retry=true){
 let at=localStorage.ua_access
 let r=await fetch('./api/'+path,{method,headers:{...(at?{Authorization:'Bearer '+at}:{}),...(data?{'Content-Type':'application/json'}:{})},body:data?JSON.stringify(data):undefined})
 if(r.status===401&&retry&&localStorage.ua_refresh){
 if(!refreshing)refreshing=(async()=>{let token=localStorage.ua_refresh;let r=await fetch('/api/v1/auth/refresh',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({refreshToken:token})});if(r.ok){let v=await r.json();if(token===localStorage.ua_refresh){localStorage.ua_access=v.accessToken;localStorage.ua_refresh=v.refreshToken}}})().finally(()=>refreshing=null)
 await refreshing;return api(path,method,data,false)}
 let o=await r.json().catch(()=>({}));if(!r.ok){if(r.status===401){user=null;$('account').textContent='登录'}throw Error(o.error||'请求未完成，请稍后重试')}return o
}
async function auth(){if(!localStorage.ua_access&&!localStorage.ua_refresh){user=null;$('account').textContent='登录';return}
 try{user=await api('me');$('account').textContent=user.name}catch{$('account').textContent='登录';user=null}}
window.addEventListener('storage',e=>{if(e.key==='ua_access')auth()})
function login(){modal('使用主站账号','<p>登录后即可跨设备保存、恢复历史版本、发布皮肤和使用 AI 绘制。当前草稿保存在这台设备。</p><a href="/login" target="_blank" rel="noopener">在新标签页登录主站 ↗</a><button id="logged" class="black">我已登录</button>');on('logged',async()=>{await auth();if(!user)throw Error('尚未检测到登录，请完成主站验证后再试');close();say('已登录 '+user.name);if(view==='mine')page('mine')})}
on('account',()=>user?page('mine'):login())
let saving=false
async function saveCloud(asNew=false){
 if(!user){login();return false}if(saving)return false
 if(cloudId&&owner!==user.id&&!asNew)throw Error('当前作品属于另一账号，请另存为新作品')
 saving=true;let tick=version,id=asNew?null:cloudId,obj=doc
 try{$('cloud').disabled=true;let r=await api('projects','POST',{id,rev:asNew?0:rev,doc:pack(doc),poster:portrait(doc).toDataURL()})
 if(doc===obj){
 if(thread!==r.id){
  try{const key='studio.chat.'+user.id+'.',old=localStorage.getItem(key+thread);if(old)localStorage.setItem(key+r.id,old)}catch{}
  thread=r.id
 }
 cloudId=r.id;rev=r.rev;owner=user.id;dirty=tick!==version;persist()}say('已保存到云端 · 版本 '+r.rev);return doc===obj&&!dirty}
 finally{saving=false;$('cloud').disabled=false}}
on('cloud',()=>saveCloud())
async function versions(id){
 if(!user)return login();if(!id)throw Error('请先将作品保存到云端')
 let r=await api('projects/'+id+'/versions');modal('版本历史',r.items.map(v=>`<button data-ver="${v.rev}">版本 ${v.rev} <small>${new Date(v.time).toLocaleString()}</small></button>`).join('')+'<small>恢复后先作为本机草稿，云端保存时创建新版本。</small>')
 all('[data-ver]').forEach(b=>b.onclick=async()=>{try{if(!protect())return;let r=await api('projects/'+id+'?v='+b.dataset.ver);start(validate(r.doc),id,r.rev);changed()}catch(e){err(e)}})
}
async function publish(){
 if(!user)return login()
 modal('发布到公开皮肤库','<p>将发布「'+esc(doc.name)+'」的可见像素与主站昵称。其他人可以下载并再次创作。隐藏层、旧版本和 AI 提示词不会公开。</p><label><input id="license" type="checkbox"> 我有权分享这套作品，并同意公开再创作</label><button class="black" id="pubok">保存并发布</button>')
 on('pubok',async()=>{if(!$('license').checked)throw Error('请确认分享权限');if(!(await saveCloud()))return;await api('projects/'+cloudId+'/publish','POST',{rev});close();say('已发布到公开皮肤库');page('gallery')})
}
async function page(v,tab='all'){
 view=v;all('[data-view]').forEach(b=>b.classList.toggle('active',b.dataset.view===v))
 $('edit').hidden=v!=='edit';$('library').hidden=v==='edit'
 if(v==='edit'){draw();return}
 let mine=v==='mine',lib=$('library')
 lib.innerHTML=`<div class="head"><h1>${mine?'我的作品':'公开皮肤库'}</h1><input type="search" id="search" placeholder="搜索作品或作者" aria-label="搜索作品或作者"></div><div class="chips" id="filters"></div><div id="cards" class="cards"></div><div id="more"></div>`
 let rows=[],pageNo=0
 $('filters').innerHTML=(mine?[['all','云端作品'],['local','本机草稿']]:[['all','全部'],['community','社区发布'],['samples','原生模板']]).map(([k,n])=>`<button class="${tab===k?'active':''}" data-filter="${k}">${n}</button>`).join('')
 all('[data-filter]').forEach(b=>b.onclick=()=>page(v,b.dataset.filter))
 function cards(){
 if(view!==v||!lib.contains(list))return
 list.replaceChildren();let q=$('search').value.toLowerCase()
 rows.filter(r=>(r.name+' '+r.author).toLowerCase().includes(q)).forEach(r=>{
 let card=document.createElement('article');card.className='card'
 card.innerHTML=`<button title="查看 ${esc(r.name)}"></button><div class="line"><strong>${esc(r.name)}</strong><button title="作品操作">${ic('ellipsis')}</button></div><small>${esc(r.author)}${r.public?' · 已发布':''}</small>`
 if(r.local)card.firstChild.append(portrait(doc))
 else if(r.sample)nativeSkin(r.sample).then(d=>card.firstChild.append(portrait(d))).catch(()=>card.firstChild.textContent='原生素材未安装')
 else{let img=new window.Image();img.style='width:85%;image-rendering:pixelated'; img.src=r.poster;img.alt=r.name;card.firstChild.append(img)}
 card.querySelectorAll('button').forEach(b=>b.onclick=async()=>{try{
 if(r.local){page('edit');return}
 const sample=r.sample!==undefined
 const res=sample?null:await api((mine?'projects/':'gallery/')+r.id)
 const d=sample?await nativeSkin(r.sample):validate(res.doc)
 modal(d.name,'<div id="featured"></div><small>'+esc(r.author)+'</small>'+btn('openItem','pencil',mine?'打开作品':'复制到画室','','black')+btn('getAndroid','download','下载安卓皮肤包')+btn('getZip','download','下载桌面模组 ZIP')+(mine?btn('his','history','历史版本')+(r.public?btn('unpub','lock','撤下公开版本'):'')+btn('delItem','trash-2','删除云端作品'):(!sample?btn('share','copy','复制分享链接')+(user?.admin?btn('unpub','lock','管理员下架'):''):'')))
 $('featured').append(portrait(d));on('openItem',()=>{if(protect()){start(d,mine?r.id:null,mine?res.rev:0);if(!mine)changed()}});on('getAndroid',()=>androidExport(d));on('getZip',()=>zip(d))
 if($('share'))on('share',async()=>{await navigator.clipboard.writeText(location.origin+location.pathname+'?skin='+r.id);$('share').textContent='链接已复制'})
 if(mine){on('his',()=>versions(r.id));on('delItem',async()=>{if(!confirm('删除本作品及历史和公开版本？此操作无法撤销。'))return;await api('projects/'+r.id,'DELETE');if(cloudId===r.id){cloudId=null;rev=0;changed()}close();page(v)})}
 if($('unpub'))on('unpub',async()=>{if(!confirm('确定撤下此公开版本？'))return;await api('projects/'+r.id+'/publish','DELETE');close();page(v,tab)})
 }catch(e){err(e)}})
 list.append(card)
 })
 if(!list.children.length)list.innerHTML='<p class="empty">'+(q?'没有找到匹配的作品':mine?'暂时没有云端作品':'暂时没有社区作品')+'</p>'
 renderIcons()
 }
 const list=$('cards');$('search').oninput=cards
 if(mine&&tab==='local'){rows.push({local:true,name:doc.name,author:'本机 · 当前草稿'});cards();return}
 if(mine&&!user){await auth();if(!user){list.innerHTML=btn('sign','cloud','登录后查看云端作品');on('sign',login);renderIcons();return}}
 const samples=nativeRoles.map(name=>({name,sample:name,author:'手机版 v28 · 原生模板'}))
 if(!mine&&tab!=='community'){rows.push(...samples);cards()}
 if(tab==='samples')return
 async function loadMore(){
 try{let r=await api((mine?'projects':'gallery')+'?page='+pageNo)
 if(!lib.contains(list))return;pageNo++;rows.push(...r.items);cards();$('more').innerHTML=r.more?'<button class="border" id="nextPage">加载更多</button>':'';if(r.more)on('nextPage',loadMore)
 }catch(e){err(e)}}
 await loadMore()
}
all('[data-view]').forEach(b=>b.onclick=()=>page(b.dataset.view))
async function ai(){
 if(!user)return login()
 const p=part(),idx=index,tick=version,key='studio.chat.'+user.id+'.'+thread
 let history=[],pending=null,working=false
 try{const state=JSON.parse(localStorage.getItem(key));history=state?.history||[]
 if(state?.pending?.idx===idx&&state.pending.base===JSON.stringify(flat(p)))pending=state.pending}catch{}
 const free=Date.now()<Date.parse('2027-01-01T00:00:00+08:00')
 modal('AI 对话 · '+names[idx],'<div class="chatbar"><small>'+(free?'北京时间 2027 年 1 月 1 日前免费，不限次数':'每日最多 12 次，另有全站额度')+'</small><button id="resetChat">清空对话</button></div><div id="messages" role="log"></div><div id="proposal"></div><div class="compose"><textarea id="prompt" maxlength="2000" placeholder="描述想法，或接着修改上一稿…" aria-label="消息"></textarea><div class="chatbar"><select id="aimode" aria-label="对话模式"><option value="auto">自动判断</option><option value="chat">仅对话</option><option value="detail">添加细节</option><option value="palette">重新配色</option><option value="redraw">重绘部件</option></select><button id="generate" class="black">发送 ↑</button></div></div><small>直接调用底层模型，发送最近对话和当前部件像素。对话仅保存在本机，不随作品公开。</small>')
 const log=$('messages'),input=$('prompt'),send=$('generate'),box=$('proposal'),reset=$('resetChat')
 function save(){try{localStorage.setItem(key,JSON.stringify({history,pending}))}catch{$('err').textContent='空间不足，对话仅在本次窗口保留'}}
 function bubble(role,text){const el=document.createElement('div');el.className=role;el.textContent=text;log.append(el);log.scrollTop=log.scrollHeight}
 function render(){
 log.replaceChildren();box.replaceChildren()
 if(!history.length)bubble('assistant','想怎么改这张皮肤？可以先聊配色，也可以直接让我画。')
 for(const m of history)bubble(m.role,m.content)
 if(pending){
 box.append(bmp(p,pending.pixels));box.insertAdjacentHTML('beforeend','<button id="apply" class="black">应用到新图层</button><button id="discard">放弃预览</button>')
 on('discard',()=>{if(!working){pending=null;save();render()}})
 on('apply',()=>{if(working)return;if(tick!==version||index!==idx)throw Error('画布已改变，请重新生成')
 if(p.layers.length>=12)throw Error('图层已满，请先合并图层')
 mutate(()=>{if(!pending.overlay)p.layers.forEach(l=>l.on=false);p.layers.push(layer('AI 绘制',pending.overlay||pending.pixels));li=p.layers.length-1})
 pending=null;save();close();say('已应用，可撤销')})
 }
 requestAnimationFrame(()=>log.scrollTop=log.scrollHeight)
 }
 reset.onclick=()=>{if(!working&&confirm('清空本工程对话和未应用的预览？')){history=[];pending=null;save();render()}}
 input.onkeydown=e=>{if(e.key==='Enter'&&!e.shiftKey&&!e.isComposing&&matchMedia('(pointer:fine)').matches){e.preventDefault();send.click()}}
 on('generate',async()=>{
 const prompt=input.value.trim(),mode=$('aimode').value;if(!prompt||working)return
 working=true;send.disabled=reset.disabled=true;send.textContent='思考中…';input.value='';$('err').textContent=''
 bubble('user',prompt)
 try{
 const pixels=pending?.pixels||flat(p),colors=[...new Set(pixels.filter(Boolean))].slice(0,40)
 const rows=Array.from({length:p.h},(_,y)=>pixels.slice(y*p.w,(y+1)*p.w).map(n=>n?'0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcd'[colors.indexOf(n)]||'0':'.').join(''))
 const r=await api('draw','POST',{prompt,mode,history:history.slice(-32),idx,w:p.w,h:p.h,colors:colors.map(hex),rows})
 if(!log.isConnected||tick!==version)return
 if(r.action!=='chat'){
 let a=blank(p.w,p.h),overlay=null
 if(r.action==='palette'){const map=new Map(colors.map((v,i)=>[v,rgba(r.palette[i])]));a=pixels.map(v=>map.get(v)??v)}
 else{
 for(const [x,y,w,h,c] of r.rects)for(let j=y;j<Math.min(p.h,y+h);j++)for(let i=x;i<Math.min(p.w,x+w);i++)a[j*p.w+i]=rgba(c)
 if(r.action==='detail'){
 if(!pending||pending.overlay)overlay=a.map((v,i)=>v||pending?.overlay?.[i]||0)
 a=a.map((v,i)=>v||pixels[i])
 }}
 pending={idx,base:JSON.stringify(flat(p)),pixels:a,overlay}
 }
 history.push({role:'user',content:prompt},{role:'assistant',content:r.reply||'已生成预览，可以继续修改。'})
 history=history.slice(-120);save()
 }catch(e){input.value=prompt;throw e}finally{working=false;send.disabled=reset.disabled=false;send.textContent='发送 ↑';if(log.isConnected)render()}
 })
 render()
}
on('ai',ai)
setTitle();color('#e86731');setTool('pen');refresh()
if(restored)persist()
else nativeSkin('Orange').then(d=>{if(!version&&!dirty&&view==='edit'&&!$('modal').open&&!drag)start(d)}).catch(e=>say(e.message))
auth().then(async()=>{let key=new URLSearchParams(location.search).get('skin');if(key&&/^[a-f0-9-]{36}$/.test(key)){try{let r=await api('gallery/'+key);let d=validate(r.doc);modal(d.name,'<div id="sharedPreview"></div>'+btn('useShared','pencil','复制到画室')+btn('getShared','download','下载安卓皮肤包'));$('sharedPreview').append(portrait(d));on('useShared',()=>{if(protect()){start(d);changed()}});on('getShared',()=>androidExport(d))}catch(e){err(e)}}})

function mobileNew(){
 modal('新建手机版皮肤','<label for="spec">选择游戏原生角色</label><select id="spec">'+profileOptions('Orange',false)+'</select><small id="dims"></small><div id="nativePreview"></div><button id="createSkin" class="black">使用原生皮肤</button><button id="emptySkin">按此尺寸新建空白画布</button>')
 const info=()=>{let v=sizes[$('spec').value];$('dims').textContent='正面头部 '+v[0].join(' × ')+'　背面头部 '+v[1].join(' × ')+'　尾巴 '+v.at(-1).join(' × ')}
 const show=async()=>{info();const role=$('spec').value,box=$('nativePreview'),b=$('createSkin');box.replaceChildren();b.disabled=true
 if(role==='Default'){box.textContent='默认尺寸可用于新建空白画布';return}
 try{const d=await nativeSkin(role);if(box.isConnected&&role===$('spec').value){box.replaceChildren(portrait(d));b.disabled=false}}catch(e){box.textContent=e.message}}
 $('spec').onchange=show;show()
 on('createSkin',async()=>{const d=await nativeSkin($('spec').value);if(protect())start(d)})
 on('emptySkin',()=>{if(protect())start(setProfile(preset(),$('spec').value))})
}
function androidExport(d){
 const match=infer(d.parts),hasMobile=ids.some(i=>d.parts[i]&&(d.parts[i].w!==files[i][1]||d.parts[i].h!==files[i][2]))
 const selected=match!=='Original'?match:hasMobile?'Original':'Orange'
 modal('导出安卓皮肤','<div class="apk-intro"><strong>未知伤亡 · Android</strong><small>6.7.2 / v28　文件夹导入</small></div><label for="spec">贴图尺寸</label><select id="spec">'+profileOptions(selected)+'</select><div id="preflight"></div><button class="black" id="getMobile">下载手机版 ZIP</button><button class="border" id="sendMobile">分享给手机</button><div class="howto"><b>如何在手机上使用</b><ol><li>在文件管理器中解压 ZIP。</li><li>打开游戏设置 → 皮肤 → 选择文件夹。</li><li>选中直接包含 Head 或 Body 的作品文件夹，在「我的皮肤」中选择作品。</li></ol><small>游戏读取 PNG 文件夹，不能直接选择 ZIP。使用前请保留原来的皮肤备份。</small></div>')
 let zipData,file
 function inspect(){
  const m=$('spec').value
  zipData=androidZip(d,m)
  const {count,total,skipped,changes,copies,root,blob}=zipData
  const labels=skipped.map(i=>names[i]).join('、')
  const ignored=d.parts.filter((p,i)=>!ids.includes(i)&&flat(p).some(Boolean)).length
  $('preflight').innerHTML=`<div class="apkcheck"><div><b>${count} / 34</b> 个部件<span>${(total/1024).toFixed(1)} KB</span></div><p>${count?'PNG 尺寸和文件大小已检查':'当前作品没有可供手机版使用的像素'}</p><small>${esc(root)}/ → Head/ · Body/</small></div>${copies.length?'<small>未单独绘制的头部使用另一面补齐。</small>':''}${changes.length?'<small>将按所选规格用最近邻方式缩放 '+changes.length+' 张图。仅影响导出副本。</small>':''}${ignored?'<small>'+ignored+' 张桌面扩展图保留在原工程中，不写入手机包。</small>':''}${skipped.length?'<details><summary>查看 '+skipped.length+' 个空部件</summary><small>'+labels+'</small></details>':''}`
  $('getMobile').disabled=!blob
  file=blob?new File([blob],root+'-Android.zip',{type:'application/zip'}):null
  $('sendMobile').hidden=!file||!navigator.canShare?.({files:[file]})
 }
 $('spec').onchange=inspect;inspect()
 on('getMobile',()=>{if(file){download(file,file.name);$('getMobile').textContent='再次下载手机版 ZIP'}})
 on('sendMobile',async()=>{if(file)try{await navigator.share({files:[file],title:d.name})}catch(e){if(e.name!=='AbortError')throw e}})
}
const pointers=new Map()
let pinch=null
function centerDistance(){
 const [a,b]=[...pointers.values()]
 return {x:(a.x+b.x)/2,y:(a.y+b.y)/2,dist:Math.max(1,Math.hypot(a.x-b.x,a.y-b.y))}
}
stage.addEventListener('pointerdown',e=>{
 if(e.pointerType!=='touch'||e.target.closest('button'))return
 pointers.set(e.pointerId,{x:e.clientX,y:e.clientY})
 if(pointers.size<2&&!pinch)return
 e.stopImmediatePropagation();stage.setPointerCapture(e.pointerId)
 if(drag){
  if(!['pan','select'].includes(drag.t)){const last=hist.pop();if(last){doc.parts[index]=last.p;li=last.l}future=drag.futureBefore||[]}
  sel=drag.sub?drag.area:null;drag=null;refresh()
 }
 if(pointers.size===2){const c=centerDistance(),r=stage.getBoundingClientRect();pinch={...c,zoom,dx,dy,unit,ox:c.x-r.left-r.width/2-dx,oy:c.y-r.top-r.height/2-dy}}
},true)
stage.addEventListener('pointermove',e=>{
 if(!pointers.has(e.pointerId))return
 pointers.set(e.pointerId,{x:e.clientX,y:e.clientY})
 if(!pinch)return
 e.stopImmediatePropagation()
 if(pointers.size!==2)return
 const c=centerDistance()
 zoom=Math.min(8,Math.max(.25,pinch.zoom*c.dist/pinch.dist))
 const base=Math.max(1,Math.floor(Math.min((stage.clientWidth-52)/part().w,(stage.clientHeight-72)/part().h)))
 const ratio=Math.min(70,Math.max(1,Math.round(base*zoom)))/pinch.unit
 dx=pinch.dx+c.x-pinch.x+pinch.ox*(1-ratio);dy=pinch.dy+c.y-pinch.y+pinch.oy*(1-ratio);draw()
},true)
for(const event of ['pointerup','pointercancel','lostpointercapture'])stage.addEventListener(event,e=>{
 if(!pointers.has(e.pointerId))return;pointers.delete(e.pointerId)
 if(pinch){e.stopImmediatePropagation();if(!pointers.size)pinch=null}
},true)
on('mobileNew',mobileNew)
on('quickMobile',()=>androidExport(doc))
on('mobileIntro',()=>modal('安卓移植版 · 快速入门','<p>单指落笔，双指缩放和平移。点底栏的颜色、图层、预览切换面板，点左侧色块快速选色。</p><p>头部与表情分别保存。默认「头部」对应 HeadBack，选「正面头部」能单独绘制正面。若其中一张为空，导出时自动使用另一张补齐。</p><p>点「导出 → 安卓移植版」下载，解压后在游戏的皮肤设置里选中包含 Head 或 Body 的目录。只保留 PNG 贴图，分层备份请另存 .furuwu。</p>'+btn('goNative','file-plus-2','新建原生尺寸作品')))
$('body').addEventListener('click',e=>{if(e.target.closest('#goNative'))mobileNew()})
