// CC0 field recordings. See README for the original Freesound pages.
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';

const assets = 'common/src/main/resources/assets/farkle';
const cache = 'common/build/field';
mkdirSync(cache, {recursive:true});
mkdirSync(assets+'/sounds/table', {recursive:true});

function recording(id, author, sha, filter) {
  const file = cache+'/'+id+'.mp3';
  const url = 'https://cdn.freesound.org/previews/'+Math.floor(id/1000)+'/'+id+'_'+author+'-hq.mp3';
  if (!existsSync(file)) execFileSync('curl', ['-fsSL',url,'-o',file], {windowsHide:true});
  if (createHash('sha256').update(readFileSync(file)).digest('hex') !== sha)
    throw Error('Unexpected recording: '+file);
  const bytes = execFileSync('ffmpeg',['-v','error','-i',file,'-ac','1','-ar','48000',
    '-af',filter,'-f','f32le','pipe:1'], {maxBuffer:20e6,windowsHide:true});
  return new Float32Array(bytes.buffer,bytes.byteOffset,bytes.length/4);
}

const cup = recording(466141,9159316,'2cc7ba88e90170acb673dac8e26d80259055e295a27a7d6727bfc72445a214dc',
  'highpass=f=105,equalizer=f=430:t=q:w=1:g=-3,highshelf=f=3300:g=2');
const dice = recording(591487,10423687,'5b626778b6487c1d024624ad6b5d811999c705af61c407ecac44e2527d11ef55',
  'highpass=f=185,equalizer=f=680:t=q:w=1:g=-3');
const hide = recording(399540,4519159,'ce34e7e91278ad4b91bb77300b22b4a54558a5e39e10e1bae7ac7b96d46fb113',
  'highpass=f=190,lowpass=f=7400');

// Milliseconds. Keep transients intact and taper the room tone before the next hit.
function cut(source, start, end, attack=1, release=25) {
  const pcm = source.slice(start*48,end*48);
  let peak = 0;
  for (let i=0; i<pcm.length; i++) {
    pcm[i] *= Math.min(1,i/(48*attack),(pcm.length-1-i)/(48*release));
    peak = Math.max(peak,Math.abs(pcm[i]));
  }
  if (!peak) throw Error('Empty cut at '+start);
  return pcm.map(x => x/peak);
}
// Align the first strong transient across variants. Keep 4 ms for the attack,
// even on the cup takes that had a quieter preparatory tap before the slam.
function align(clip) {
  const start = Math.max(0, clip.findIndex(x => Math.abs(x) >= 0.6) - 4*48);
  return clip.slice(start).map((x,i) => x*Math.min(1,i/48));
}
const effects = {
  slam: [cut(cup,4922,5156),cut(cup,12012,12295),cut(cup,4880,5156),cut(cup,11980,12220)],
  // The cup is empty here. End before the loose dice in the source take.
  down: [cut(cup,5165,5340),cut(cup,4934,5040),cut(cup,12033,12123),cut(cup,1294,1390)],
  rim: [[1770,2260],[1790,2290],[1830,2300],[1750,2220]].map(([a,b])=>cut(cup,a,b,55,65)),
  spill: [cut(cup,6830,6960),cut(cup,7057,7200),cut(cup,13700,13850),cut(cup,17930,18090)],
  leather: [[130,420],[430,741],[1430,1710],[2010,2290]].map(([a,b])=>cut(hide,a,b,24,65)),
  rattle: [cut(cup,2933,3111),cut(cup,3130,3332),cut(cup,4164,4360),cut(cup,10507,10690)],
  single: [cut(cup,157,309),cut(cup,565,702),cut(cup,2445,2588),cut(cup,5900,6035)],
  clack: [cut(dice,6401,6453,1,12),cut(dice,10063,10124,1,14),
          cut(dice,10188,10283),cut(dice,15265,15350)],
  roll: [cut(dice,6392,6690),cut(dice,10060,10470),cut(dice,14070,14310),cut(dice,15150,15460)],
  slide: [cut(dice,162,315),cut(dice,401,550),cut(dice,638,801),cut(dice,2360,2490)],
  gather: [cut(cup,6830,7055),cut(cup,7057,7380),cut(cup,15510,15920),cut(cup,17930,18320)]
};
const events = {};
for (const [name, clips] of Object.entries(effects)) {
  const sounds = clips.map((clip,i) => {
    const path = 'table/'+name+(i+1);
    const timed = ['slam','down','rattle','single','clack','spill','slide','gather'].includes(name);
    const pcm = (timed ? align(clip) : clip).map(x=>x*0.81);
    execFileSync('ffmpeg',['-v','error','-y','-f','f32le','-ar','48000','-ac','1','-i','pipe:0',
      '-c:a','libvorbis','-q:a','6',assets+'/sounds/'+path+'.ogg'],{input:Buffer.from(pcm.buffer),windowsHide:true});
    return 'farkle:'+path;
  });
  events['table.'+name] = {sounds};
}
writeFileSync(assets+'/sounds.json',JSON.stringify(events,null,2)+'\n');
