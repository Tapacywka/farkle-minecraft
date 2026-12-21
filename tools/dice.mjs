import {writeFileSync} from 'node:fs';
import {crc32, deflateSync} from 'node:zlib';
const u32 = n => {const b=Buffer.alloc(4); b.writeUInt32BE(n); return b};
function chunk(name,data) {
  const block=Buffer.concat([Buffer.from(name),data]);
  return Buffer.concat([u32(data.length),block,u32(crc32(block))]);
}
function paint(name,w,h,pixel) {
  const stride=w*4+1, data=Buffer.alloc(stride*h);
  for(let y=0;y<h;y++) for(let x=0;x<w;x++){
    let [r,g,b,a=255]=pixel(x,y);
    data.set([r,g,b,a].map(c=>Math.round(Math.max(0,Math.min(255,c)))),stride*y+1+4*x);
  }
  writeFileSync('common/src/main/resources/assets/farkle/textures/entity/'+name+'.png', Buffer.concat([
    Buffer.from('89504e470d0a1a0a','hex'),chunk('IHDR',Buffer.concat([u32(w),u32(h),Buffer.from([8,6,0,0,0])])),
    chunk('IDAT',deflateSync(data)),chunk('IEND',Buffer.alloc(0))
  ]));
}
const noise=(x,y)=>Math.sin(x*517+y*317+71)*3156%1;
const shade=(color,n)=>color.map((c,i)=>c+n*[1,.9,.76][i]);
const pips=[[4],[0,8],[0,4,8],[0,2,6,8],[0,2,4,6,8],[0,2,3,5,6,8]];
paint('carved_die',96,16,(u,y)=>{
  const face=u>>4, x=u%16, d=Math.min(x,y,15-x,15-y);
  if(d===0)return [201,167,119];
  for(const i of pips[face]){
    const a=Math.abs(x-[3,7.5,12][i%3]), v=y-[3,7.5,12][Math.floor(i/3)], b=Math.abs(v);
    const r=face===0?2.5:1.5;
    if(Math.max(a,b)<=r && (face!==0 || a+b<2*r)){
      return shade(face===0?[171,41,23]:[57,33,23],v<=-r+0.5?-16:v>=r-0.5?14:0);
    }
    if(v>r && v<=r+1 && a<r)return [255,246,209];
  }
  return shade([240,219,174],(noise(u>>1,y>>1)>0.42?-7:0)+(d===1?9:0));
});
// Repeating six-pixel folds and eight-pixel panels. The lower half is the inner lining.
paint('leather_beaker',56,32,(x,y)=>{
  const u=x%14, grain=noise(x>>1,y>>1)>0.4?7:0;
  if(y>=16)return shade([70,35,23],grain-(y-16)*2);
  if(y===0||y===15)return [218,158,78];
  if(y===1||y===14)return u===9||u===10?[101,56,28]:[163,96,39];
  if(y===2||y===13)return [62,30,18];
  if(y===3||y===12)return u%2?[207,145,78]:[94,42,22];
  if(u===0||u===5)return [81,37,21];
  if(u<6)return shade([104,47,26],grain);
  const d=Math.abs(u-9.5)+Math.abs(y-7.5);
  if(d===3)return [179,96,47];
  if(d===2)return [75,35,20];
  if(d===1)return [205,126,56];
  return shade([124,59,32],grain);
});
paint('contact',32,32,(x,y)=>{
  const r=Math.hypot(x-15.5,y-15.5)/16;
  return [32,13,5,164*Math.max(0,1-r*r)**2];
});
