// Run with node tools/table.mjs from the project root. One texel = 1/32 block.
import { readFileSync, writeFileSync } from 'node:fs';
import { crc32, deflateSync } from 'node:zlib';
import assert from 'node:assert/strict';
const base = 'common/src/main/resources/assets/farkle/';
const u32 = n => {const b = Buffer.alloc(4); b.writeUInt32BE(n); return b};
function chunk(name, data) {
  const block = Buffer.concat([Buffer.from(name), data]);
  return Buffer.concat([u32(data.length), block, u32(crc32(block))]);
}
function texture(name, paint) {
  const data = Buffer.alloc(64 * 193);
  for (let y=0; y<64; y++) for (let x=0; x<64; x++) {
    data.set(paint(x,y), y*193+1+x*3);
  }
  writeFileSync(base+'textures/block/'+name+'.png', Buffer.concat([
    Buffer.from('89504e470d0a1a0a','hex'),
    chunk('IHDR',Buffer.concat([u32(64),u32(64),Buffer.from([8,2,0,0,0])])),
    chunk('IDAT',deflateSync(data)),chunk('IEND',Buffer.alloc(0))
  ]));
}
const noise = (x,y) => Math.sin((x*13+y*71+29)*35.12)*43758.54 % 1;
const shade = (rgb,v) => rgb.map((c,i)=>Math.round(c+v*[1,0.82,0.57][i]));
const walnut = [105,60,37], bronze = [185,125,58];
function grain(x,y) {
  return 4*noise(x,y)+7*noise(Math.floor((x+y*5)/8),y)+4*Math.sin(x*0.33+y*7);
}
texture('tavern_oak',(x,y)=>{
  const a=Math.min(x,63-x), b=Math.min(y,63-y), d=Math.min(a,b);
  if (d<4) {
    // Brass corner straps and recessed square pins.
    if (Math.max(a,b)<8) {
      if ((a===2 && b===2) || (Math.max(a,b)===6 && d===2)) return [72,43,29];
      return shade(bronze, [30,8,-9,-41][d]+noise(x,y)*8);
    }
    return shade(walnut,[25,0,-10,-37][d]+(a<b ? grain(y,x) : grain(x,y)));
  }
  const row=Math.floor((y-4)/8), v=(y-4)%8;
  const tone=[-8,5,-2,7,-4,3,-7][row];
  const dx=x-[15,44,21,52,10,37,29][row], dy=v-(row%2?3:4);
  const r=dx*dx+5*dy*dy;
  const knot=r<4?-28:r<10?9:r<18?-12:0;
  const bevel=[-20,7,0,0,0,0,1,-4][v];
  return shade([150,96,57],tone+grain(x,y)+bevel+knot+(d===4?-23:d===5?-7:0));
});
texture('tavern_frame',(x,y)=>{
  if (y<8) return shade(walnut,[20,-3,-27,18,0,-7,-15,-32][y]+grain(x,y));
  if (y<16) return shade(bronze,[25,8,-10,-40][y%4]+grain(x,y));
  if (y<32) return shade(walnut,grain(x,y)+(y===16?-26:0));
  return shade(walnut,grain(y,x)+[9,1,-4,-14,0,6,2,-9][x%8]);
});
// The table and removable board have separate origins, surfaces and texture sets.
// All lengths below are in Minecraft model units (16 per block).
texture('inn_table',(x,y)=>{
  const d=Math.min(x,y,63-x,63-y);
  const a=Math.min(x,63-x), b=Math.min(y,63-y);
  if (a>=2 && a<=3 && b>=2 && b<=3) return shade([66,39,23],(a+b-5)*20);
  const v=x%8, row=x>>3;
  const tone=[6,-4,9,-2,7,-6,3,6][row];
  const seam=[-22,7,0,0,2,0,-1,-5][v];
  return shade([102,65,41],grain(y,x)+tone+seam+(d===0?18:d===1?4:0));
});
const tableTextures={particle:'farkle:block/inn_table',wood:'farkle:block/inn_table',frame:'farkle:block/tavern_frame'};
const boardTextures={particle:'farkle:block/tavern_oak',field:'farkle:block/tavern_oak',frame:'farkle:block/tavern_frame'};
const itemPath=base+'models/item/dice_table.json';
const display=JSON.parse(readFileSync(itemPath)).display;
const tableHeight=14, boardHeight=2, inset=2, rail=1.5;
assert.equal(tableHeight+boardHeight,16);
const modelDir=base+'models/block/';
function save(path,elements,textures,display) {
  const header=JSON.stringify({parent:'minecraft:block/block',textures,display},null,2).slice(0,-2);
  writeFileSync(path,header+',\n  "elements": [\n    '+elements.map(e=>JSON.stringify(e)).join(',\n    ')+'\n  ]\n}\n');
}
function translate(elements,dx,dy,dz) {
  const shift=([x,y,z])=>[x+dx,y+dy,z+dz];
  return elements.map(e=>({...e,from:shift(e.from),to:shift(e.to)}));
}
// Design a NW quarter. Mirroring the solid before computing UVs keeps grain
// continuous at both centre seams. Only external faces are emitted.
function quarter(i) {
  const east=i&1, south=i>>1, ox=east*16, oz=south*16;
  const table=[], board=[];
  function part(dest,x,y,z,X,Y,Z,band,top,skip='') {
    if(east) [x,X]=[16-X,16-x];
    if(south) [z,Z]=[16-Z,16-z];
    const faces={};
    const uv=(a,b,c,d,texture='#frame')=>({texture,uv:[a/2,b/2,c/2,d/2]});
    const side=(a,b)=>uv(a,band,b,band+Y-y);
    if(z!==0 || !south) faces.north=side(32-ox-X,32-ox-x);
    if(Z!==16 || south) faces.south=side(ox+x,ox+X);
    if(x!==0 || !east) faces.west=side(oz+z,oz+Z);
    if(X!==16 || east) faces.east=side(32-oz-Z,32-oz-z);
    if(top==='#field') {
      // The four-pixel corner straps fill precisely the width of the raised rails.
      const map=p=>y<boardHeight ? 16+(p-16)*14/(16-inset-rail) :
        p<=inset+rail ? (p-inset)*2/rail :
        p>=32-inset-rail ? 32-(32-inset-p)*2/rail : 16+(p-16)*14/(16-inset-rail);
      faces.up=uv(map(ox+x),map(oz+z),map(ox+X),map(oz+Z),top);
    } else if(top==='#wood') faces.up=uv(ox+x,oz+z,ox+X,oz+Z,top);
    else if(top) faces.up=uv(x,16+z,X,16+Z);
    faces.down=uv(x,32-Z,X,32-z);
    for(const dir of skip.split(' ')) {
      const actual=dir==='west' && east?'east':dir==='north' && south?'south':dir;
      delete faces[actual];
    }
    dest.push({from:[x,y,z],to:[X,Y,Z],faces});
  }

  // Flat, usable tabletop even if the board layer is omitted.
  part(table,0,12,0,16,tableHeight,16,0,'#wood');
  part(table,0.5,11,0.5,16,12,16,2.5);
  part(table,5,9,2,16,11,3,8,false,'west');
  part(table,2,9,5,3,11,16,8,false,'north');
  part(table,1,9,1,5,11,5,16,false,'down');
  part(table,1,8,1,5,9,5,4);
  part(table,1.5,3,1.5,4.5,8,4.5,17,false,'down');
  part(table,1,2,1,5,3,5,4,true,'down');
  part(table,1,0,1,5,2,5,1.5);

  // The underside is at local y=0. The narrow dark foot casts a stepped
  // reveal below the lighter tray. No rail overlaps another at a corner.
  const a=inset, b=a+rail, h=boardHeight;
  part(board,a+0.5,0,a+0.5,16,0.5,16,3.5);
  part(board,a,0.5,a,16,h,16,1.5,'#field');
  part(board,a,h,a,b,h+1,b,4,'#field','down');
  delete board.at(-1).faces[east?'west':'east'];
  delete board.at(-1).faces[south?'north':'south'];
  part(board,b,h,a,16,h+1,b,0,'#field','west down');
  part(board,a,h,b,b,h+1,16,0,'#field','north down');
  return {table,board,ox,oz};
}
// Don't draw a second face where the board meets its support.
function mountedOnTable(board) {
  return translate(board,0,tableHeight,0).map(e=>{
    const faces={...e.faces};
    if(e.from[1]===tableHeight) delete faces.down;
    return {...e,faces};
  });
}
const multipart=[], variants={}, tableAll=[], boardAll=[];
for(let i=0;i<4;i++) {
  const {table,board,ox,oz}=quarter(i);
  const offset=parts=>translate(parts,ox-8,0,oz-8);
  tableAll.push(...offset(table));
  boardAll.push(...offset(board));
  const mounted=mountedOnTable(board);
  for (const [name,parts,textures] of [['dice_table',table,tableTextures],['dice_board',mounted,boardTextures]]) {
    save(modelDir+name+'_'+i+'.json',parts,textures);
    multipart.push({when:{corner:String(i)},apply:{model:'farkle:block/'+name+'_'+i}});
  }
  save(modelDir+"dice_board_ground_"+i+".json",board,boardTextures);
  variants["corner="+i]={model:"farkle:block/dice_board_ground_"+i};
}
writeFileSync(base+'blockstates/dice_table.json',JSON.stringify({multipart},null,2)+'\n');
writeFileSync(base+"blockstates/dice_board.json",JSON.stringify({variants},null,2)+"\n");
assert.equal(Math.max(...tableAll.map(e=>e.to[1])),tableHeight);
assert.equal(Math.min(...boardAll.map(e=>e.from[1])),0);
const all=[...tableAll,...mountedOnTable(boardAll)];
for (const [i,a] of all.entries()) {
  for (const b of all.slice(i+1)) {
    assert(a.to.some((v,j)=>v<=b.from[j] || b.to[j]<=a.from[j]), 'intersecting table parts');
  }
  for(const f of Object.values(a.faces)) assert(f.uv.every(v=>v>=0 && v<=16));
}
save(modelDir+'dice_board.json',boardAll,boardTextures);
save(modelDir+'tavern_table.json',tableAll,tableTextures);
save(itemPath,all,{...tableTextures,field:boardTextures.field},display);
save(base+"models/item/dice_board.json",boardAll,boardTextures,display);
