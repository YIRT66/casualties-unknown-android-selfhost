import files from './format.json'
export const names='头部 嘴部 小嘴 伤痕一 愈合一 伤痕二 愈合二 伤痕三 愈合三 睁眼 闭眼 半闭眼 半闭眼背面 开心 惊慌 难过 难过背面 害怕 害怕背面 回望 专注 专注背面 眼伤 眼伤愈合 鼻部 上身 下身 上臂 前臂 前手 后手 大腿 小腿 脚掌 尾巴 头部填充 头部轮廓 胸部填充 胸部轮廓 腹部填充 腹部轮廓 上臂填充 上臂轮廓 前臂填充 前臂轮廓 手部填充 手部轮廓 大腿填充 大腿轮廓 小腿填充 小腿轮廓 足部填充 足部轮廓 面部标记 眼部标记 正面头部'.split(' ')
export const hex=n=>'#'+(n>>>0).toString(16).padStart(8,'0').slice(0,6)
export const rgba=s=>parseInt(s.replace('#','')+'ff',16)>>>0
export const blank=(w,h)=>Array(w*h).fill(0)
export function canvas(w,h){let c=document.createElement('canvas');c.width=w;c.height=h;return c}
export function flat(p){let a=blank(p.w,p.h);for(let l of p.layers)if(l.on)l.px.forEach((v,i)=>{if(v)a[i]=v});return a}
export function bmp(p,px=flat(p)){let c=canvas(p.w,p.h),ctx=c.getContext('2d'),im=ctx.createImageData(p.w,p.h),v=new DataView(im.data.buffer);px.forEach((n,i)=>v.setUint32(i*4,n));ctx.putImageData(im,0,0);return c}
export function layer(name,px){return {name,on:true,px}}
export function preset(){
 return {name:'未命名皮肤',version:2,parts:files.map(([path,w,h])=>({path,w,h,layers:[layer('底稿',blank(w,h))]}))}
}
export function portrait(doc,face=9,flip=false,focus=-1){
 const c=canvas(100,100),g=c.getContext('2d');g.imageSmoothingEnabled=false
 if(flip){g.translate(100,0);g.scale(-1,1)}
 const mobile=doc.parts[0].w!==38
 const draw=(i,x,y,r=0,shadow=false)=>{
  const p=doc.parts[i];if(!p)return
  const px=flat(p),a=bmp(p,px)
  g.save();g.translate(x,y);g.rotate(r);if(shadow)g.filter='brightness(70%)'
  if(mobile){
   const scale=1.55
   let X=-p.w/2,Y=-p.h/2
   if(i===34){
    let right=-1,top=p.h,bottom=0
    px.forEach((v,j)=>{if(v){right=Math.max(right,j%p.w);top=Math.min(top,Math.floor(j/p.w));bottom=Math.max(bottom,Math.floor(j/p.w))}})
    X=-right;Y=-(top+bottom)/2
   }
   g.drawImage(a,Math.round(X*scale),Math.round(Y*scale),Math.round(p.w*scale),Math.round(p.h*scale))
  }else g.drawImage(a,-Math.floor(p.w/2),-Math.floor(p.h/2))
  g.restore()
 }
 if(mobile){
  draw(34,57,57,-.12);draw(27,62,42,-.35,true);draw(28,66,56,.07,true);draw(30,66,65,0,true)
  for(let side of [1,-1]){let x=57+side*4;draw(31,x,65,-.15,side>0);draw(32,x,78,.12,side>0);draw(33,x+1,87,0,side>0)}
  draw(26,57,53);draw(25,57,40);draw(27,51,43,.12);draw(28,51,57,-.18);draw(29,53,67)
  const head=focus>=0&&focus<=8?focus:flat(doc.parts[55]).some(Boolean)?55:0
  draw(head,62,25);draw(face,62,25);if(focus===24)draw(24,62,25)
  return c
 }
 draw(34,32,57,-.16);draw(27,65,41,-.33,true);draw(28,69,55,.15,true);draw(30,69,64,0,true)
 for(let side of [1,-1]){let x=55+side*6;draw(31,x,64,-.15,side>0);draw(32,x,77,.12,side>0);draw(33,x+1,85,0,side>0)}
 draw(26,55,54);draw(25,55,39);draw(27,45,43,.11);draw(28,44,56,-.25);draw(29,47,66);const front=doc.parts[55]&&flat(doc.parts[55]).some(Boolean);const head=focus>=0&&focus<=8?focus:front?55:0;draw(head,57,22);draw(face,57,22);if(focus===24)draw(24,57,22)
 return c
}
export function pack(d){return {...d,parts:d.parts.map(p=>({...p,layers:p.layers.map(l=>({...l,px:btoa(String.fromCharCode(...new Uint8Array(Uint32Array.from(l.px).buffer)))}))}))}}
export function unpack(d){return {...d,parts:d.parts.map(p=>({...p,layers:p.layers.map(l=>({...l,px:Array.from(new Uint32Array(Uint8Array.from(atob(l.px),c=>c.charCodeAt(0)).buffer))}))}))}}
export {files}
