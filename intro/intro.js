(() => {
/* 四个开场页共用：滚动进度、主循环、返回主页 */
const root = document.documentElement, $ = (q, e = document) => e.querySelector(q);
const clamp = (x, a = 0, b = 1) => x < a ? a : x > b ? b : x, ramp = (x, a, b) => clamp((x - a) / (b - a)), soft = x => x * x * (3 - 2 * x), mix = (a, b, t) => a + (b - a) * t, follow = (dt, k) => 1 - Math.exp(-dt * k);
const on = (e, v) => { if (e.classList.contains('on') !== !!v) e.classList.toggle('on'); };
/* 从主页的卡片点进来的：画面已经在位，文字淡入就行；返回时退回去，卡片会缩回原处 */
const FROM = (() => { try { const u = new URL(document.referrer); return u.origin === location.origin && u.pathname === '/'; } catch { return false; } })();
$('.back').addEventListener('click', e => { if (FROM && history.length > 1) { e.preventDefault(); history.back(); } });
for (const t of ['pageswap', 'pagereveal']) addEventListener(t, e => { for (const k of ['ready', 'finished', 'updateCallbackDone']) e.viewTransition?.[k].catch(() => {}); }); // 另一头不支持过渡时，安静地直接换页
if (!root.classList.contains('js')) return;
$('.top').addEventListener('click', e => { e.preventDefault(); scrollTo({ top: 0, behavior: 'smooth' }); });
const pin = $('.pin'), act = $('.act'), bar = $('.bar'), skip = $('.skip'), hint = $('.hint'), fine = matchMedia('(pointer:fine)').matches;
let L = 1, W = 1, H = 1, y = scrollY, s = 0, still = 0, last = performance.now(), size = () => {}, draw = () => {};
function measure() { L = pin.offsetHeight; W = root.clientWidth; H = innerHeight; size(); }
function tick(now) {
  requestAnimationFrame(tick); const gap = now - last; last = now; const dt = clamp(gap / 1000, 0, .05), d = scrollY - y; if (Math.abs(d) < .4) { y = scrollY; still += dt; } else { y += d * follow(dt, fine ? 13 : 26); still = 0; }
  s = y / L; bar.classList.toggle('off', scrollY > act.offsetHeight - L + 12); draw(dt, gap, now); // s：已经往下滑了几屏
}
const start = () => { measure(); addEventListener('resize', measure); addEventListener('load', measure); y = scrollY; s = y / L; requestAnimationFrame(tick); };

// 和首页共用玻璃球的位置、色相和时间。滚动时，光球依次变色、分出四颗水滴，再合为一颗。
const canvas = $('canvas',pin), pen=canvas.getContext('2d'), paint=Timbre.make();
const chapters=[...pin.querySelectorAll('.say')], choices=[...pin.querySelectorAll('.choices button')], devices=[...pin.querySelectorAll('.outputs span')];
const copies=['收一点浑浊感，让歌词和高音更清楚。','把歌手往前推一点，伴奏稍稍退后。','给高频多一点空间，人声仍在中间。','鼓点更有分量，贝斯更有存在感。','让镲片的尾音和弦乐的细节更明亮。','给低频一点厚度，把高音放柔。','收住轰鸣声，让小声的对白更清晰。','释放音效引擎，回到系统原声。'];
let chapter=-1, selected=0, tintIndex=-1, t=0, device=-1, pulse=0, phase=0, pos;
if(FROM)try{t=Number(sessionStorage.getItem('timbre-phase'))||0;sessionStorage.removeItem('timbre-phase')}catch{}
function select(i) {
  selected=i; pulse=1;
  choices.forEach((b,j)=>b.setAttribute('aria-pressed',String(i===j)));
  $('#explain').textContent=copies[i];
}
choices.forEach((b,i)=>b.addEventListener('click',()=>select(i)));
size=()=>{
  const scale=Math.min(window.devicePixelRatio||1,2,Math.sqrt(2400000/(W*L)));
  canvas.width=Math.round(W*scale);canvas.height=Math.round(L*scale);
  pen.setTransform(scale,0,0,scale,0,0);
  pos=Timbre.layout(W,L);
};
draw=(dt)=>{
  const i=s<.61?0:s<1.64?1:s<2.67?2:3;
  if(chapter!==i){chapter=i;chapters.forEach((c,j)=>{on(c,i===j);c.inert=i!==j});on(skip,i===1||i===2);on(hint,i===0);}
  const split=soft(ramp(s,1.45,1.95))*(1-soft(ramp(s,2.4,2.93)));
  if(i===2){const n=Math.min(3,Math.floor(ramp(s,1.72,2.55)*4));if(n!==device){device=n;pulse=1;devices.forEach((el,j)=>el.classList.toggle('lit',j===n));}}
  const k=i===1?selected:i===2?[0,2,1,5][device]:0;
  if(k!==tintIndex){root.style.setProperty('--tone',`rgb(${Timbre.inks[k][1]})`);tintIndex=k;}
  phase+=dt; if(still>.9 && phase<1/30 && pulse<.02)return;
  t+=phase;phase=0;pulse*=Math.exp(-dt*4.6);
  const [x,y,r]=pos,wide=W>=L;
  const shift=soft(ramp(s,.22,.97))*(1-soft(ramp(s,2.52,3.15)));
  const u=x+(wide?0:Math.sin(s*Math.PI)*r*.09), v=y-(wide?0:r*.22*shift), radius=r*(1-.17*shift-.14*split);
  paint(pen,W,L,t+s*.85,k,[u,v,radius],null,split,pulse);
  if(split>.01){
    pen.save();pen.translate(u,v);pen.globalAlpha=split;pen.lineWidth=1.35;
    for(let j=0;j<4;j++){
      const theta=[-1.84,-.37,1.29,2.83][j]+.16*Math.sin((t+s*.85)*.7+j*3)+split*.55;
      const distance=radius*(1.21+.19*(j%2)+split*.37);
      pen.beginPath();pen.arc(Math.cos(theta)*distance,Math.sin(theta)*distance,radius*(.19+(j===device?.05:0)),0,2*Math.PI);
      pen.strokeStyle=j===device?'#fff':'#ffffff4d';pen.stroke();
    }
    pen.restore();
  }
};
start();
})();
