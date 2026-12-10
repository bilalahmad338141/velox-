'use strict';
(() => {
  const $ = id => document.getElementById(id);
  const all = selector => [...document.querySelectorAll(selector)];
  const T = VeloxTrip, native = window.VeloxAndroid;
  const read = key => { try { return localStorage.getItem('velox-'+key); } catch { return null; } };
  const save = (key,value) => { try { localStorage.setItem('velox-'+key,value); return true; } catch { return false; } };
  const preference = (key,values) => values.includes(read(key)) ? read(key) : values[0];
  let unit=preference('unit',Object.keys(T.units)), theme=preference('theme',['dark','light']);
  let view=preference('view',['gauge','minimal']), trip=T.create(), active=false, sequence=0;
  let watch=null, timer=null, staleTimer=null, stopped=null, metres=null, installEvent=null;
  let history=[];
  try { history=JSON.parse(read('history') || '[]').filter(row =>
    row && ['start','duration','distance','max','average'].every(k=>Number.isFinite(row[k]) && row[k]>=0)).slice(0,100); } catch {}
  const nsvg='http://www.w3.org/2000/svg';
  const reduced=matchMedia('(prefers-reduced-motion: reduce)');
  let needle,fill,frame=0,display=0,target=0;
  const fmtTime = ms => {
    const s=Math.floor(ms/1000), minutes=Math.floor(s/60);
    return (minutes>=60 ? Math.floor(minutes/60)+':' : '')+String(minutes%60).padStart(2,'0')+':'+String(s%60).padStart(2,'0');
  };
  function position(angle,radius) {
    const rad=angle*Math.PI/180;
    return [180+radius*Math.sin(rad),151-radius*Math.cos(rad)];
  }
  function arc(radius) {
    return 'M'+position(-133,radius).join(' ')+' A'+radius+' '+radius+' 0 1 1 '+position(133,radius).join(' ');
  }
  function svg(tag,attrs) {
    const el=document.createElementNS(nsvg,tag);
    Object.entries(attrs).forEach(([key,val])=>el.setAttribute(key,val));
    $('dial-art').append(el);
    return el;
  }
  function buildDial() {
    $('dial-art').replaceChildren();
    svg('path',{d:arc(142),fill:'none',class:'dial-track','stroke-width':2});
    fill=svg('path',{d:arc(142),fill:'none',class:'dial-fill','stroke-width':4,pathLength:1,'stroke-dasharray':'1 1'});
    const divisions={kmh:7,mph:9,ms:8}[unit];
    const ticks=divisions*7;
    for(let i=0;i<=ticks;i++){
      const angle=-133+i*266/ticks,major=i%7===0;
      const [x1,y1]=position(angle,134),[x2,y2]=position(angle,major?123:129);
      svg('line',{x1,y1,x2,y2,class:major?'major':'tick','stroke-width':major?1.7:1});
      if(major) {
        const [x,y]=position(angle,109);
        svg('text',{x,y,'text-anchor':'middle','dominant-baseline':'middle',class:'dial-label'}).textContent=Math.round(i*T.units[unit].limit/ticks);
      }
    }
    needle=svg('path',{d:'M176 17 L180 6 L184 17 Z',class:'needle'});
  }
  function paint() {
    const val=display*T.units[unit].scale;
    const fraction=Math.max(0,Math.min(1,val/T.units[unit].limit));
    fill.style.opacity=fraction>0 ? '1' : '0';
    fill.style.strokeDashoffset=1-fraction;
    needle.setAttribute('transform','rotate('+(-133+266*fraction)+' 180 151)');
    $('speed').textContent=active && trip.speed===null ? '—' : Math.round(val);
  }
  function animate(ms) {
    cancelAnimationFrame(frame); target=ms ?? 0;
    const from=display,start=performance.now();
    if(reduced.matches || document.hidden || ms===null || target===display) {display=target;paint();return;}
    function tick(now) {
      const t=Math.min(1,(now-start)/320);
      display=from+(target-from)*(1-(1-t)**3);paint();
      if(t<1) frame=requestAnimationFrame(tick);
    }
    frame=requestAnimationFrame(tick);
  }
  function status(state,label,message='') {
    document.body.dataset.state=state;$('status').textContent=label;$('notice').textContent=message;
  }
  function stats() {
    const u=T.units[unit],s=active ? T.summary(trip) : stopped;
    $('distance').textContent=((s?.distance ?? 0)/u.divisor).toFixed(2);
    $('distance-unit').textContent=u.distance;
    $('maximum').textContent=Math.round((s?.max ?? 0)*u.scale);
    $('average').textContent=Math.round((s?.average ?? 0)*u.scale);
    $('elapsed').textContent=fmtTime(s?.duration ?? 0);
    $('altitude').textContent=trip.altitude===null ? '—' : Math.round(trip.altitude);
    $('direction').textContent=trip.heading===null ? '—' : ['N','NE','E','SE','S','SW','W','NW'][Math.round(trip.heading/45)%8];
    $('heading-arrow').style.transform='rotate('+(trip.heading ?? 0)+'deg)';$('heading-arrow').style.opacity=trip.heading===null?'.35':'1';
    $('accuracy').textContent=trip.accuracy===null ? (active ? 'Searching…' : 'Awaiting location') : '± '+Math.round(trip.accuracy)+' m';
    document.body.style.setProperty('--quality',trip.accuracy===null ? 0 : Math.max(.06,1-trip.accuracy/80));
  }
  function showTrips() {
    const list=$('trip-list');list.replaceChildren();
    if(!history.length){
      const section=document.createElement('div');section.className='empty';
      const title=document.createElement('h2');title.textContent='No trips yet';
      const detail=document.createElement('p');detail.textContent='Completed trips appear here after your first GPS fix.';
      section.append(title,detail);list.append(section);return;
    }
    const u=T.units[unit];
    for(const record of history) {
      const row=document.createElement('article');row.className='trip-row';
      const left=document.createElement('div'),title=document.createElement('strong'),detail=document.createElement('small'),dist=document.createElement('b');
      title.textContent=new Date(record.start).toLocaleString(undefined,{dateStyle:'medium',timeStyle:'short'});
      detail.textContent=fmtTime(record.duration)+' · Top '+Math.round(record.max*u.scale)+' '+u.label;
      dist.textContent=(record.distance/u.divisor).toFixed(2)+' '+u.distance;left.append(title,detail);row.append(left,dist);list.append(row);
    }
  }
  function prefs() {
    document.documentElement.dataset.theme=theme;
    document.querySelector('[name=theme-color]').content=theme==='dark'?'#101713':'#e6ede5';
    if(native) native.setLight(theme==='light');
    document.body.classList.toggle('focus',view==='minimal');
    $('focus').setAttribute('aria-pressed',view==='minimal');
    $('theme').value=theme;$('view').value=view;$('unit').value=unit;
    all('[data-unit]').forEach((b,i)=>{const on=b.dataset.unit===unit;b.setAttribute('aria-pressed',on);if(on)b.parentNode.style.setProperty('--index',i)});
    all('.speed-unit,#speed-unit').forEach(el=>el.textContent=T.units[unit].label);
    buildDial();paint();stats();showTrips();
  }
  function change(key,value) {
    if(key==='unit') unit=value;
    if(key==='theme') theme=value;
    if(key==='view') view=value;
    save(key,value);prefs();
  }
  function route() {
    const id=['trips','settings'].includes(location.hash.slice(1))?location.hash.slice(1):'drive';
    document.querySelector('nav').style.setProperty('--tab',['drive','trips','settings'].indexOf(id));
    all('.page').forEach(p=>p.hidden=p.id!==id);
    all('nav a').forEach(a=>{if(a.hash==='#'+id)a.setAttribute('aria-current','page');else a.removeAttribute('aria-current')});
    window.scrollTo(0,0);
  }
  function finish(message='') {
    if(!active)return;
    const token=sequence;active=false;++sequence;
    clearInterval(timer);clearTimeout(staleTimer);
    if(native)native.stop(token);else if(watch!==null)navigator.geolocation.clearWatch(watch);
    watch=null;stopped=T.summary(trip);
    if(trip.fixes) {
      history=[stopped,...history].slice(0,100);
      if(!save('history',JSON.stringify(history))) message+=' Trip history is available for this session only.';
      showTrips();
    }
    T.noFix(trip);animate(0);stats();$('tracking').classList.remove('stop');$('tracking').lastElementChild.textContent='Start tracking';
    status('idle','GPS standby',message.trim());
  }
  function missing(label,message) {
    T.noFix(trip);animate(null);stats();status('search',label,message);
  }
  function fix(token,pos) {
    if(!active || token!==sequence) return;
    if(!T.accept(trip,pos,metres)) {
      if(trip.accuracy>65){animate(null);stats();status('search','Weak signal','Waiting for a more precise location.');}
      return;
    }
    clearTimeout(staleTimer);
    staleTimer=setTimeout(()=>missing('Signal lost','Waiting for a fresh GPS fix.'),Math.max(0,T.maxGap-(Date.now()-pos.timestamp)));
    status('live','GPS active');stats();animate(trip.speed);
  }
  function error(token,code) {
    if(!active || token!==sequence)return;
    if(code===1)finish(native?'Location access is off. Allow location in Android app settings, then start again.':'Location access is off. Allow location in your browser settings, then start again.');
    else missing('Searching',code===3?'GPS timed out. Still listening for a fix.':'Position unavailable. Check that location is on.');
  }
  async function start() {
    if(active){finish();return;}
    if(!native && !navigator.geolocation){status('idle','GPS unavailable','Open Velox over HTTPS or install the Android app to use location.');return;}
    const token=++sequence;trip=T.create();active=true;stopped=null;
    $('tracking').classList.add('stop');$('tracking').lastElementChild.textContent='Finish trip';
    status('search','Acquiring GPS','Waiting for your first location fix.');stats();animate(null);
    timer=setInterval(stats,1000);
    try {
      metres=metres || await T.kernel();if(!active || token!==sequence)return;
      if(native)native.start(token);
      else watch=navigator.geolocation.watchPosition(p=>fix(token,p),e=>error(token,e.code),{enableHighAccuracy:true,timeout:15000,maximumAge:0});
    } catch {if(active && token===sequence)finish('Tracking could not start. Reload Velox and try again.');}
  }
  window.veloxFix=fix;window.veloxError=error;window.veloxBackground=()=>finish('Trip ended when Velox left the foreground.');
  window.addEventListener('pagehide',()=>finish());
  window.addEventListener('hashchange',route);
  all('[data-unit]').forEach(b=>b.onclick=()=>change('unit',b.dataset.unit));
  ['theme','unit','view'].forEach(k=>$(k).onchange=e=>change(k,e.target.value));
  $('focus').onclick=()=>change('view',view==='gauge'?'minimal':'gauge');
  $('tracking').onclick=start;
  window.addEventListener('beforeinstallprompt',e=>{e.preventDefault();installEvent=e;$('install').hidden=false;});
  $('install').onclick=async()=>{if(installEvent){await installEvent.prompt();await installEvent.userChoice;installEvent=null;$('install').hidden=true;}};
  if(!native && 'serviceWorker' in navigator) navigator.serviceWorker.register('./sw.js').catch(()=>{});
  $('downloads').hidden=Boolean(native);
  prefs();route();
})();
