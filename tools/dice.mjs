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
  writeFileSync('common/src/main/resources/assets/farkle/textures/'+(name.endsWith('_icon')||name==='dice_pouch'?'item/':'entity/')+name+'.png', Buffer.concat([
    Buffer.from('89504e470d0a1a0a','hex'),chunk('IHDR',Buffer.concat([u32(w),u32(h),Buffer.from([8,6,0,0,0])])),
    chunk('IDAT',deflateSync(data)),chunk('IEND',Buffer.alloc(0))
  ]));
}
const noise=(x,y)=>Math.sin(x*517+y*317+71)*3156%1;
const shade=(color,n)=>color.map((c,i)=>c+n*[1,.9,.76][i]);
const pips=[[4],[0,8],[0,4,8],[0,2,6,8],[0,2,4,6,8],[0,2,3,5,6,8]];
const materials = {
  carved_die:[240,219,174], lucky_die:[255,230,152], weighted_die:[176,146,112],
  favourable_die:[213,141,96], even_die:[135,177,177], odd_die:[180,196,134], pie_die:[242,179,93]
};
// Keep ornament outside the pip grid, including on the six face.
const cuts={
  lucky_die:     {ink:[76,43,20],trim:[168,101,28],mark:'star'},
  weighted_die:  {ink:[38,33,30],trim:[72,61,51],mark:'iron'},
  favourable_die:{ink:[82,28,21],trim:[121,54,30],mark:'braid'},
  even_die:      {ink:[22,47,63],trim:[47,91,99],mark:'pairs'},
  odd_die:       {ink:[42,60,30],trim:[69,103,49],mark:'vines'},
  pie_die:       {ink:[99,46,16],trim:[156,79,22],mark:'crust'}
};
// Fold the rim into eight identical sectors. Only the outer three pixels carry trim.
function carving(style,edge,n){
  switch(style){
    case 'star': return edge===1&&n>=12 || edge===2&&n>=15;
    case 'iron': return edge===1 || edge===2&&n<=3;
    case 'braid': return edge===1&&(n<=6||n>=10);
    case 'pairs': return edge===1&&(n===8||n===9||n===12||n===13);
    case 'vines': return edge===1&&n<=8 || edge===2&&n<=3;
    case 'crust': return edge===1&&n%4<2;
  }
}
// Pixel centres and grid centres are measured from the left/top boundary.
// Even-sized marks stay centred on both the middle and outer grid lines.
function diePixel(base,style,face,x,y,size){
  const u=Math.min(x,size-1-x), v=Math.min(y,size-1-y);
  const edge=Math.min(u,v), n=Math.max(u,v);
  const icon=size===16;
  const step=icon?4:9;
  const radius=icon?1:3;
  for(const i of pips[face]){
    const dx=Math.abs(x+.5-size/2-(i%3-1)*step);
    const dy=Math.abs(y+.5-size/2-(Math.floor(i/3)-1)*step);
    if(Math.max(dx,dy)<radius && (icon || dx+dy<5)){
      const ink=face===0?[171,41,23]:(style?.ink??[57,33,23]);
      return shade(ink,Math.max(dx,dy)>1.5?-9:0);
    }
  }
  if(icon && edge===0)return [0,0,0,0];
  if(style && carving(style.mark,icon?edge*2-1:edge,icon?n*2:n))return style.trim;
  if(edge===0)return shade(base,-39);
  const grain=noise(u>>(icon?0:1),v>>(icon?0:1));
  return shade(base,(grain>.42?-6:0)+(edge===1?6:0));
}
for(const [name,base] of Object.entries(materials)){
  const style=cuts[name];
  paint(name,192,32,(x,y)=>diePixel(base,style,x>>5,x%32,y,32));
  if(style)paint(name+'_icon',16,16,(x,y)=>diePixel(base,style,4,x,y,16));
}
paint('dice_pouch',16,16,(x,y)=>{
  const d=Math.abs(x-7.5);
  if(y===0||y===15||d>=[0,5,4,3,4,5,6,6,7,7,7,7,6,5,4][y])return [0,0,0,0];
  if(y===4||x===10&&y>4&&y<10)return [232,180,91];
  return shade([144,87,46],(x%4===0?-21:0)-d*4-(y>11?25:0)+noise(x,y)*8);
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
// Wool lining, edge binding, brass studs and dark oak frame.
paint('dice_tray',80,48,(x,y)=>{
  const u=Math.min(x,79-x),v=Math.min(y,47-y),d=Math.min(u,v);
  if(u<6&&v<6&&u+v<=6)return shade([178,125,62],d===1?38:-10);
  if(d<3)return shade([102,59,32],[17,0,-29][d]+noise(x,y)*8);
  if(d===3)return [190,144,75];
  if(d===4)return [22,44,32];
  if(d===5 && (u+v)%4<2)return [102,126,83];
  return shade([49,86,67],noise(x>>1,y>>1)*5+noise(x,y)*3-(d<8?5:0));
});
paint('pouch_leather',64,32,(x,y)=>{
  const u=x%8, seam=x%16===0;
  if(y>=24)return shade([48,25,17],noise(x,y)*5);
  if(y===0||y===1)return shade([191,128,63],u%3===0?-19:0);
  if(y===4||y===5)return shade([219,174,99],(x+y)%3===0?-35:0);
  if(y===6||y===7)return [65,34,19];
  if(seam && y>10)return [74,41,23];
  if(x%16===1 && y%3!==0)return [194,136,76];
  const fold=[-32,-21,-8,3,14,9,5,-11][u]*Math.max(0,1-(y-8)/9);
  return shade([151,87,47],noise(x>>1,y>>1)*11+noise(x,y)*4+fold-(y>19?22:0));
});
