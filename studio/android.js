import profile from './android.json'
import {flat,blank,layer,bmp,files,canvas} from './art'
import {zipSync} from 'fflate'
export const {ids,sizes}=profile
export const profiles=Object.keys(sizes)
export const dimensions=(id,mode)=>sizes[mode]?.[ids.indexOf(id)]||files[id].slice(1)
export function validSize(id,w,h){
 return [files[id].slice(1),...profiles.map(k=>dimensions(id,k))].some(([a,b])=>a===w&&b===h)
}
export function rescale(a,w,h,W,H){
 if(w===W&&h===H)return a.slice()
 const result=blank(W,H)
 for(let y=0;y<H;y++)for(let x=0;x<W;x++)result[y*W+x]=a[Math.floor((y+.5)*h/H)*w+Math.floor((x+.5)*w/W)]
 return result
}
export function upgrade(doc){
 if(doc.parts.length===55)doc.parts.push({path:files[55][0],w:38,h:24,layers:[layer('正面头部',blank(38,24))]})
 doc.version=2
 return doc
}
export function setProfile(doc,mode){
 const result=upgrade(structuredClone(doc))
 for(let id of ids){let p=result.parts[id],[w,h]=dimensions(id,mode)
 for(let l of p.layers)l.px=rescale(l.px,p.w,p.h,w,h)
 p.w=w;p.h=h}
 result.profile=mode
 return result
}
export function infer(parts){
 const known=profiles.filter(m=>ids.every(i=>{const [w,h]=dimensions(i,m);return parts[i].w===w&&parts[i].h===h}))
 return known[0]||'Original'
}
export function androidZip(d,mode,folder=true){
 const entries={},skipped=[],changes=[],copies=[]
 const root=(d.name.replace(/[\\/:*?"<>|\u0000-\u001f]/g,'_').replace(/^[.\s_]+|[.\s]+$/g,'').slice(0,36)||'MySkin')
 const get=id=>d.parts[id]&&flat(d.parts[id])
 let total=0
 for(let id of ids){
  let part=d.parts[id],px=get(id)
  if(!px?.some(Boolean)&&[0,55].includes(id)){
   let source=id===0?55:0
   if(get(source)?.some(Boolean)){part=d.parts[source];px=get(source);copies.push(id)}
  }
  if(!px?.some(Boolean)){skipped.push(id);continue}
  let [w,h]=mode==='Original'?[part.w,part.h]:dimensions(id,mode)
  if(w!==part.w||h!==part.h)changes.push(id)
  let bytes=Uint8Array.from(atob(bmp({w,h},rescale(px,part.w,part.h,w,h)).toDataURL().split(',')[1]),s=>s.charCodeAt(0))
  if(bytes.length>256*1024)throw Error('单张贴图超过手机版 256 KB 限制')
  const file=files[id][0]
  entries[(folder?root+'/':'')+file]=bytes;total+=bytes.length
 }
 const count=Object.keys(entries).length
 if(count>256)throw Error('贴图数量超过手机版限制')
 return {count,total,skipped,changes,copies,root,blob:count?new Blob([zipSync(entries)],{type:'application/zip'}):null}
}
export function profileOptions(selected,original=true){
 return (original?['Original',...profiles]:profiles).map(k=>`<option value="${k}" ${k===selected?'selected':''}>${k==='Original'?'保留当前尺寸':k==='Default'?'默认角色 · 原生尺寸':k+' · 内置规格'}</option>`).join('')
}
