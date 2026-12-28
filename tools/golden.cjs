// Erzeugt Sollwerte aus dem Original (HTML): node golden.cjs <html> <csv> <ausgabe.json>
const fs=require('fs'),[,,html,csv,out]=process.argv;
let js=fs.readFileSync(html,'utf8').split('<script>')[1].split('/*BOOT*/')[0];
const TODAY='2026-12-27';let n=0;
js=js.replace(/T=\(\)=>\{.*?slice\(0,10\)\},/s,`T=()=>'${TODAY}',`).replace(/uid=\(\)=>.*?slice\(-3\),/,`uid=()=>'u'+(globalThis.__n++),`);
// Fehler im Original: add() liefert bei negativen Schritten ungültige Monate (Spendenideen, „letzte 12 Monate“)
if(!js.includes('m=m%12+1'))throw 'add() nicht gefunden';js=js.replace('m=m%12+1','m=(m%12+12)%12+1');
if(!js.includes(`T=()=>'${TODAY}'`)||!js.includes('__n++'))throw 'Ersetzung fehlgeschlagen';
const el=new Proxy(function(){},{get:(t,k)=>k===Symbol.toPrimitive?()=>'':el,set:()=>true,apply:()=>el});
const api=new Function('document','localStorage','matchMedia','location','history','addEventListener','window','navigator',js+`
;return{clean,fromCSV,toCSV,mrg,blend,cnts,setAll:x=>{set(x);LAST=JSON.stringify(X)},calc(){
 const o={sw:{},inst:{},sort:{}};
 S.forEach(s=>o.sw[s.id]={cost:cost(s),fm:fm(cost(s)),pays:pays(s).map(p=>[p.d,p.a,p.c,p.k]),on:isOn(s),cur:cur(s)?.id||'',plan:plan(s)?.id||'',next:(u=>u?u.x.id+u.d:'')(nextSub(s)),sub:subSer(s),don:donSer(s),dups:dups(s.name,s.id).map(x=>x.id),pres:[...pres()[s.id]].sort(),desc:desc(s).map(x=>x.id).sort(),ancs:ancs(s).map(x=>x.id).sort(),chk:Object.keys(CK).map(k=>!!CK[k][1](s)),where:where(s).slice(3),col:(()=>{const m=/--a(\\d+)/.exec(av(s));return+m[1]})(),ltr:ltr(s),gr:['abc','imp','rat'].map(k=>GR[k](s)),months:s.since?Math.round((Date.parse(T())-Date.parse(s.since))/2629800000):0});
 I.forEach(i=>o.inst[i.id]={l:instLabel(i),p:place(i),n:iname(i),r:rootDev(i)});
 for(const k in sorter)o.sort[k]=[...S].sort(sorter[k]).map(s=>s.id);
 o.hosts=[...I].sort((a,b)=>so(sw0(a))-so(sw0(b))||instLabel(a).localeCompare(instLabel(b),'de')).map(i=>i.id);
 o.upc=upc().map(u=>u.x.id+u.d+rel(u.d));o.mon=mon();o.monf=fb(mo=mon(),12);o.tot=[tot('EUR'),tot('USD'),don('EUR'),don('USD')];o.year=[yearly('EUR'),yearly('USD')];
 o.di=D.map(di);o.csv=toCSV();
 globalThis.__card=null;const src=ideas.toString();o.ideas=ideasL();return o},X:()=>X,I:()=>I,S:()=>S};
 var mo;function ideasL(){`+/function ideas\(\)\{([\s\S]*?)return L\.length/.exec(js)[1]+`return L.map(x=>[x.p,x.A.map(s=>s.id)])}`)(el,{},()=>({matches:false,addEventListener(){}}),{hash:'#/',href:''},{state:null,replaceState(){}},()=>{},{},{});
// Zufallsdaten
let seed=7;const R=()=>(seed=(seed*1103515245+12345)%2147483648)/2147483648,ri=k=>Math.floor(R()*k),pk=a=>a[ri(a.length)],p2=x=>String(x).padStart(2,'0');
const date=()=>`${2019+ri(9)}-${p2(1+ri(12))}-${p2(pk([1,15,27,28,ri(28)+1]))}`,big=()=>pk(['2024-01-31','2024-02-29','2025-08-31','2026-12-27','2026-12-28','2026-11-27',date(),date(),date()]);
const N=['Fedora','GNOME','Proton VPN','ProtonVPN','Ärzte','apfel','Zebra','7-Zip','uBlock Origin','Über','öffi','Debian','nginx','Spotify','Émile','x','👍 Tool','Signal','signal!','Kürzel, "x"'];
function gen(dirty,legacy){
 const D=[...Array(1+ri(4))].map((_,i)=>({id:'d'+i,name:pk(['Laptop','PC','iPad','Server','Handy','TV']),type:pk(['Laptop','Desktop PC','Smartphone','TV Box','']),since:R()<.7?date():'',price:pk([0,99.99,1200,616]),c:pk(['EUR','USD']),note:pk(['','a\nb "c", d']),unused:R()<.15}));
 const S=[...Array(1+ri(12))].map((_,i)=>({id:'s'+i,name:pk(N),type:pk(['app','app','ext','script','os','de','other']),since:R()<.6?date():'',foss:R()<.5,free:R()<.4,murl:pk(['','https://a.de/x']),durl:pk(['','https://www.don.de/a?x=1','https://don.de/a/','https://p.de/?hosted_button_id=AB1']),rating:ri(6),imp:ri(6),note:pk(['','Notiz']),unused:R()<.15}));
 const x={devices:D,software:S,expenses:[...Array(ri(14))].map((_,i)=>{const d=big(),k=pk(['once','sub','sub','don','don']);return{id:'e'+i,sid:dirty&&R()<.1?'zz':pk(S).id,k,a:pk([4.99,10.99,120,35.88,0.1]),c:pk(['EUR','EUR','USD']),d,r:pk(['once','m','y']),...(R()<.3?{e:(e=>e<d?d:e)(big())}:{})}})};
 if(legacy)S.forEach(s=>{s.devs=R()<.5?[pk(D).id]:[];s.parents=[...Array(ri(3))].map(()=>pk(S).id+(R()<.4?'@'+pk(D).id:''));if(R()<.3){s.subOn=R()<.5;s.subEnd=pk(['',date()])}});
 else{x.installs=[];const lvl=Object.fromEntries(S.map((s,i)=>[s.id,i]));for(let i=0;i<ri(22);i++){const s=pk(S),h=x.installs.filter(k=>dirty?R()<.5:lvl[k.sid]<lvl[s.id]);
  x.installs.push({id:'i'+i,sid:s.id,...(h.length&&R()<.6?{dev:'',host:pk(h).id}:{dev:dirty&&R()<.1?'dx':pk(D).id,host:''}),name:pk(['','','VM Web','Instanz 2'])})}}
 return x}
const cp=x=>JSON.parse(JSON.stringify(x)),J=JSON.stringify,cases=[];
function run(raw){globalThis.__n=0;const c={raw:J(raw)};
 try{const r=api.clean(cp(raw));c.clean=r.data;c.pretty=J(r.data,null,1);c.notes=r.notes;api.setAll(cp(r.data));c.calc=api.calc();
  const S=api.S();for(let t=0;t<4&&S.length>1;t++){const a=pk(S),bad=new Set([a.id,...c.calc.sw[a.id].desc,...c.calc.sw[a.id].ancs]),b=S.filter(s=>!bad.has(s.id));if(!b.length)continue;const B=pk(b);const A2=a.id,B2=B.id;api.mrg(a,B);c.merge={a:A2,b:B2,r:cp({devices:api.X().devices,software:api.S(),installs:api.I(),expenses:api.X().expenses})};break}
  api.setAll(cp(r.data));
 }catch(e){if(!e.message)throw e;c.err=e.message;if(e.constructor.name!='Error')throw e}
 cases.push(c);return c}
const real=run(api.fromCSV(fs.readFileSync(csv,'utf8')));real.isReal=1;
for(let i=0;i<400;i++)run(gen(i%4==1,i%4==2));
const g0=()=>gen(false,false);
for(const f of[x=>x.devices[0].name=' ',x=>x.software[0].type='foo',x=>x.devices[0].since='2024-02-30',x=>x.devices[0].c='GBP',x=>x.devices[0].price='abc',x=>x.devices[0].price=-1,x=>x.software[0].murl='ftp://x',x=>delete x.expenses,x=>x.devices.push(x.devices[0]),x=>x.devices[0].id='a b',x=>x.expenses=[{sid:'s0',k:'foo',d:'2024-01-01'}],x=>x.expenses=[{sid:'s0',k:'sub',a:1,d:'2024-1-1'}],x=>x.expenses=[{sid:'s0',k:'sub',a:1,d:'2024-01-02',r:'m',e:'2024-01-01'}],x=>x.expenses=[{sid:'s0',k:'once',a:'5',d:'2024-01-02',e:'x'}],x=>x.software[0].name=null,x=>{x.software[0].rating='4.5';x.software[0].imp=9},x=>x.software[0]=5]){const x=g0();f(x);run(x)}
// Ergänzen (blend): zwei Stände mischen
const blends=[];for(let i=0;i<150;i++){globalThis.__n=0;const a=api.clean(gen(false,false)).data,b0=gen(false,false);if(i%2)for(const L of[b0.devices,b0.software,b0.installs,b0.expenses])L.forEach(o=>{for(const k of['id','sid','dev','host'])if(o[k])o[k]='n'+o[k]});const b=api.clean(b0).data;api.setAll(cp(a));const r=api.blend(cp(b));blends.push({a,b,x:{devices:r.x.devices,software:r.x.software,installs:r.x.installs,expenses:r.x.expenses},t:api.cnts(r.c)})}
fs.writeFileSync(out,J({today:TODAY,cases,blends}));console.log(cases.length,'Fälle,',cases.filter(c=>c.err).length,'Fehlerfälle,',cases.filter(c=>c.merge).length,'Merges,',blends.length,'Blends');
