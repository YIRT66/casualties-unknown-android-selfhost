// 像素画笔沿用游戏的硬边，锁色时只编辑落笔前已有的像素。
function brushSettings(){
 modal('画笔设置','<div class="brushes">'+['方笔','圆笔','点阵'].map((name,i)=>'<button data-tip="'+i+'" class="'+(tip===i?'black':'')+'">'+name+'</button>').join('')+'</div><canvas id="example" width="120" height="28"></canvas><label id="brushValue"></label><input type="range" min="1" max="16" id="brushRange"><button id="alphaLock"></button><small>锁定透明像素后，画笔只修改当前图层已有的颜色。橡皮擦仍可擦除。</small>'+btn('doneBrush','pencil','开始绘制','','black'))
 const range=$('brushRange');range.value=$('size').value
 function update(){
  const n=Number(range.value),g=$('example').getContext('2d')
  g.clearRect(0,0,120,28);g.fillStyle=$('color').value
  for(let x=12;x<108;x++){let y=Math.round(14+5*Math.sin(x/16));for(let i=0;i<n;i++)for(let j=0;j<n;j++){
   let a=x+i-Math.floor(n/2),b=y+j-Math.floor(n/2)
   if(tipAllows(i,j,n,a,b))g.fillRect(a,b,1,1)
  }}
  $('size').value=range.value;$('brushValue').textContent='笔刷大小　'+range.value+' px'
  $('alphaLock').textContent=(lockInk?'已锁定':'未锁定')+'透明像素'
  $('alphaLock').classList.toggle('active',lockInk)
  all('[data-tip]').forEach(b=>b.classList.toggle('black',Number(b.dataset.tip)===tip))
  try{localStorage.brushPrefs=JSON.stringify({tip,n})}catch{}
 }
 all('[data-tip]').forEach(b=>b.onclick=()=>{tip=Number(b.dataset.tip);update()})
 range.oninput=update;on('alphaLock',()=>{lockInk=!lockInk;update()});on('doneBrush',()=>{close();setTool('pen')});update()
}
function tipAllows(i,j,n,a,b){
 if(tip===1)return (i-(n-1)/2)**2+(j-(n-1)/2)**2<=n*n/4
 if(tip===2)return (a+b)%2===0
 return true
}
function mixer(which){
 const initial=$(which).value.slice(1).match(/../g).map(s=>parseInt(s,16)/255),[r,g,b]=initial
 let v=Math.max(...initial),d=v-Math.min(...initial),s=v?d/v:0,h=d?((v===r?(g-b)/d:v===g?2+(b-r)/d:4+(r-g)/d)*60+360)%360:0
 modal('调色','<div id="tone"><i></i></div><input id="hue" type="range" min="0" max="360" aria-label="色相"><div class="sampleLine"><span></span><b></b><code></code></div>'+btn('useTone','pipette','使用此颜色','','black'))
 const box=$('tone'),slider=$('hue');slider.value=h
 let value
 function show(){
  box.style.backgroundColor='hsl('+h+',100%,50%)'
  box.firstChild.style.left=s*100+'%';box.firstChild.style.top=(1-v)*100+'%'
  value='#'+[5,3,1].map(n=>{let k=(n+h/60)%6;return Math.round(255*(v-v*s*Math.max(0,Math.min(k,4-k,1)))).toString(16).padStart(2,'0')}).join('')
  document.querySelector('.sampleLine span').style.background=$(which).value
  document.querySelector('.sampleLine b').style.background=value
  document.querySelector('.sampleLine code').textContent=value.toUpperCase()
 }
 function adjust(e){const rect=box.getBoundingClientRect();s=Math.min(1,Math.max(0,(e.clientX-rect.left)/rect.width));v=1-Math.min(1,Math.max(0,(e.clientY-rect.top)/rect.height));show()}
 box.onpointerdown=e=>{box.setPointerCapture(e.pointerId);adjust(e)}
 box.onpointermove=e=>{if(box.hasPointerCapture(e.pointerId))adjust(e)}
 slider.oninput=()=>{h=Number(slider.value);show()}
 on('useTone',()=>{if(which==='color'){color(value);recentColors(value)}else $('back').value=value;close()})
 show()
}
for(const id of ['back','color'])$(id).onclick=e=>{e.preventDefault();mixer(id)}
on('penPrefs',brushSettings)
try{const pref=JSON.parse(localStorage.brushPrefs);if([0,1,2].includes(pref.tip)&&pref.n>=1&&pref.n<=16){tip=pref.tip;$('size').value=pref.n}}catch{}
