// Bake original, mono positional effects. Run from the project root with Node and FFmpeg (libvorbis).
import {mkdirSync, writeFileSync} from 'node:fs';
import {execFileSync} from 'node:child_process';
const assets = 'common/src/main/resources/assets/farkle';
mkdirSync(assets+'/sounds/table', {recursive:true});
const rate=48000, tau=2*Math.PI;
let state=87311;
const rand=()=> (state=state*16807%2147483647)/2147483647;
const vary=(amount)=>1+amount*(2*rand()-1);
let track;

// Excite the board, the hollow cup and the die with independent, damped modes.
function modes(at, gain, pitch, decay, partials) {
  const pos=Math.round(at*rate);
  for(const [hz,level,life] of partials){
    const freq=tau*hz*pitch*vary(.022)/rate;
    const fall=Math.exp(-1/(life*decay*rate));
    let amp=gain*level, phase=rand()*tau;
    for(let i=0;i<life*decay*rate*7;i++){
      track[pos+i]+=amp*Math.sin(i*freq+phase)*Math.min(1,i/9);
      amp*=fall;
    }
  }
}
const timber=[[108,.26,.067],[157,.52,.039],[214,.33,.023],[317,.54,.026],[405,.42,.015],
  [510,.3,.018],[691,.32,.021],[836,.33,.012],[1025,.17,.011],[1361,.16,.009]];
const shell=[[309,.26,.014],[462,.32,.011],[725,.28,.009],[1053,.32,.009],[1590,.17,.007],[2328,.17,.004]];
const bone=[[762,.29,.007],[1184,.28,.01],[1572,.25,.006],[2160,.39,.005],[2571,.32,.006],
  [3301,.43,.004],[4115,.42,.004],[5326,.42,.004],[6140,.22,.003],[8412,.23,.003]];

// Scattered early reflections, low-passed by wood and cloth.
function reflections(){
  const dry=track.slice();
  for(let n=0;n<65;n++){
    const time=.003+rand()**1.5*.136;
    const delay=Math.round(time*rate);
    const gain=(rand()-.5)*.23*Math.exp(-time/.049);
    let tail=0;
    for(let i=0;i<dry.length-delay;i++){
      tail+=.46*(dry[i]-tail);
      track[i+delay]+=tail*gain;
    }
  }
}
function friction(at,duration,gain,low,high,attack=.14){
  const pos=Math.round(at*rate), n=Math.round(duration*rate);
  let a=0,b=0,c=0;
  const u=1-Math.exp(-tau*high/rate), v=1-Math.exp(-tau*low/rate);
  for(let i=0;i<n;i++){
    const t=i/n;
    a+=u*(2*rand()-1-a);
    b+=v*(a-b);
    c+=.005*(rand()-.5-c);
    const env=Math.min(1,t/attack)*Math.pow(1-t,2);
    track[pos+i]+=gain*env*(a-b)*Math.max(.15,1+22*c);
  }
}
function tick(at,gain,pitch,muffled=false){
  modes(at,gain,pitch,1,muffled?shell:bone);
  friction(at,.014,gain*1.35,720,muffled?3800:9800,.011);
  if(!muffled) modes(at,gain*.72,vary(.09),.82,timber);
}
function cup(strength){
  const p=vary(.07);
  friction(0,.05,1,100,3400,.012);
  modes(.001,1.3,p,1.32,timber);
  modes(.002,.85,p*strength,1.13,shell);
  modes(.009,.63,p,.76,timber);
  modes(.017,.2,p,.56,timber);
  friction(.008,.123,.45,260,1500,.07);
}
const effects={
  slam:()=>cup(.83),
  down:()=>cup(1.23),
  leather:()=>{
    friction(0,.27,.39,120,870);
    let at=.004;
    const speed=vary(.25);
    for(let i=0;i<23;i++){
      const shape=Math.sin(Math.PI*(i+1)/24);
      at+=.009*speed*vary(.28)*(1.3-.76*shape);
      modes(at,.18*shape*vary(.53),.67*vary(.1),.43,shell);
      modes(at,.077*shape,vary(.07),.28,timber);
    }
  },
  rattle:()=>{
    friction(0,.13,.32,180,1850);
    let at=.001;
    for(let i=0;i<7;i++){
      tick(at,.57*vary(.56),1.25*vary(.32),true);
      tick(at+.006*rand(),.21*vary(.48),.82*vary(.21));
      at+=.004+rand()**2*.041;
    }
  },
  single:()=>tick(.001,1,vary(.17),true),
  clack:()=>{
    tick(.001,.96,vary(.21));
    if(rand()>.36) tick(.006+rand()*.009,.22,1.12*vary(.13));
  },
  roll:()=>{
    friction(0,.19,.4,340,3300);
    for(let i=0;i<5;i++)tick(.001+i*.021*vary(.13),.56*Math.pow(.68,i),vary(.17));
  },
  slide:()=>{
    tick(.001,.39,.86*vary(.14));
    friction(.004,.124,.25,300,2350);
    for(let i=0;i<13;i++) modes(.01+i*.006*vary(.08),.051*vary(.65),vary(.22),.2,timber);
    tick(.086*vary(.17),.16,vary(.14));
  },
  gather:()=>{
    friction(0,.31,.27,140,2600);
    friction(.07,.24,.14,540,3700);
    for(let i=0;i<14;i++)tick(.01+rand()*.215,.37*vary(.56),vary(.2),i%2===0);
  }
};
const events={};
for(const [name,render] of Object.entries(effects)){
  const sounds=[];
  for(let i=1;i<=4;i++){
    track=new Float32Array(rate);
    render();
    reflections();
    let peak=0,end=0;
    for(let j=0;j<track.length;j++){
      peak=Math.max(peak,Math.abs(track[j]));
      if(Math.abs(track[j])>.0001)end=j;
    }
    const pcm=track.slice(0,end+240);
    for(let j=0;j<pcm.length;j++)pcm[j]=.85*Math.tanh(1.51*pcm[j]/peak);
    const path='table/'+name+i;
    execFileSync('ffmpeg',['-v','error','-y','-f','f32le','-ar',String(rate),'-ac','1','-i','pipe:0',
      '-c:a','libvorbis','-q:a','6',assets+'/sounds/'+path+'.ogg'],{input:Buffer.from(pcm.buffer),windowsHide:true});
    sounds.push('farkle:'+path);
  }
  events['table.'+name]={sounds};
}
writeFileSync(assets+'/sounds.json',JSON.stringify(events,null,2)+'\n');
