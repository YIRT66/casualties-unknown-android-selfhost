// 由账号 App 代理固定接口，网页脚本不接触登录令牌。
let sequence=0
const requests=new Map()
window.studioReply=(id,json)=>{let f=requests.get(id);if(f){requests.delete(id);f(JSON.parse(json))}}
function mobileApi(path,method='GET',data){
 return new Promise((resolve,reject)=>{
  const id=++sequence
  const timeout=setTimeout(()=>{requests.delete(id);reject(Error('请求超时，请重试'))},125000)
  requests.set(id,r=>{clearTimeout(timeout);if(r._http>=400){if(r._http===401){user=null;$('account').textContent='登录'}reject(Error(r.error||r.message||'请求未完成'))}else resolve(r)})
  Studio.call(id,path,method,data?JSON.stringify(data):'')
 })
}
async function nativeData(role){
 const key='template.'+role
 try{let hit=localStorage.getItem(key);if(hit)return JSON.parse(hit)}catch{}
 let r=await mobileApi('native/'+role+'.json')
 try{localStorage.setItem(key,JSON.stringify(r))}catch{}
 return r
}
function mobileDownload(data,name){
 function save(url){Studio.save(name.replace(/[\\/:*?"<>|\r\n]/g,'_'),url.split(',')[1])}
 if(typeof data==='string')save(data)
 else{const reader=new FileReader();reader.onload=()=>save(reader.result);reader.onerror=()=>say('无法导出，请重试');reader.readAsDataURL(data)}
}
function openDraftDB(){
 return new Promise((resolve,reject)=>{
  const req=indexedDB.open('studioCopies',1)
  req.onupgradeneeded=()=>req.result.createObjectStore('drafts',{keyPath:'id'})
  req.onsuccess=()=>resolve(req.result)
  req.onerror=()=>reject(Error('本机存储不可用，请导出工程'))
 })
}
async function localDoc(method,value){
 const db=await openDraftDB()
 return new Promise((resolve,reject)=>{
  const tx=db.transaction('drafts',method==='getAll'?'readonly':'readwrite'),r=tx.objectStore('drafts')[method](value)
  tx.oncomplete=()=>{db.close();resolve(r.result)}
  tx.onabort=tx.onerror=()=>{db.close();reject(Error('本机存储不足，请导出工程'))}
 })
}
async function drafts(){
 const list=(await localDoc('getAll')).sort((a,b)=>b.id-a.id)
 modal('本机草稿箱',btn('snap','copy','保存当前画作的副本','','black')+'<small>副本保留所有图层，独立于自动保存。卸载前请导出工程或保存到云端。</small><div id="copies"></div>')
 on('snap',async()=>{$('snap').disabled=true;try{await localDoc('put',{id:Date.now(),doc:pack(doc),pic:portrait(doc,face,flip).toDataURL()});await drafts()}finally{if($('snap'))$('snap').disabled=false}})
 if(!list.length)$('copies').textContent='还没有副本'
 for(let item of list){
  const row=document.createElement('div');row.className='draftRow'
  row.innerHTML='<button class="openCopy"><img alt=""><span>'+esc(item.doc.name)+'<small>'+new Date(item.id).toLocaleString()+'</small></span></button><button aria-label="删除副本">'+ic('trash-2')+'</button>'
  row.querySelector('img').src=item.pic
  row.firstChild.onclick=()=>{if(protect()){start(validate(item.doc));changed()}}
  row.lastChild.onclick=async()=>{if(confirm('删除这个本机副本？'))try{await localDoc('delete',item.id);await drafts()}catch(e){err(e)}}
  $('copies').append(row)
 }
 renderIcons()
}
function focusMode(){document.body.classList.toggle('focus');requestAnimationFrame(fit)}
function recentColors(v){
 let list=[]
 try{list=JSON.parse(localStorage.recentInks||'[]')}catch{}
 if(v&&/^#[0-9a-f]{6}$/i.test(v)){list=[v,...list.filter(x=>x!==v)].slice(0,8);try{localStorage.recentInks=JSON.stringify(list)}catch{}}
 $('recent').replaceChildren()
 for(const c of list){const b=document.createElement('button');b.style.background=c;b.title=c;b.onclick=()=>{color(c);setTool('pen')};$('recent').append(b)}
}
window.studioPersist=persist
window.studioOpen=mode=>Promise.resolve(mode==='drafts'?drafts():page(mode)).catch(err)
window.studioBack=()=>{
 if($('modal').open){close();return}
 if(document.querySelector('.inspect.open')){document.querySelector('.inspect').classList.remove('open');return}
 if(view!=='edit'){page('edit');return}
 if(document.body.classList.contains('focus')){focusMode();return}
 persist();if($('saveState').textContent==='本机空间不足'&&!confirm('保存失败，确定退出并放弃未保存的修改？'))return
 Studio.leave(false)
}
on('leave',studioBack);on('zen',focusMode);on('draft',drafts)
stage.addEventListener('pointerup',()=>{if(['pen','line','fill','replace','rect','oval'].includes(tool))recentColors($('color').value)})
recentColors()
document.addEventListener('visibilitychange',()=>{if(document.hidden)persist()})
Studio.loaded()
