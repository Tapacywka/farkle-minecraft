// Draws what the menus and the hints of the mod are made of: parchment, a carved frame, gold leaf, painted bands and keys.
// Run with node tools/gui.mjs from the project root.
import { writeFileSync } from 'node:fs';
import { assets, paint } from './png.mjs';

const hex = s => [1, 3, 5].map(i => parseInt(s.slice(i, i + 2), 16));
const tones = (...list) => list.map(hex);
const wood = { O: '#150c08', D: '#24150e', M: '#432a1c', W: '#523523', L: '#79543a', H: '#9a7150' };
const gold = tones('#8f6c2c', '#b68f3f', '#cfa94f', '#dcba63', '#ead08a');
const paper = tones('#8a734a', '#a08a5e', '#b39e72', '#c0ac80', '#c9b78d', '#d2c19a');
const red = tones('#350d0c', '#481211', '#571816', '#651f1b');
const navy = tones('#121a26', '#182231', '#1e2a3c', '#263448');
const slate = tones('#4a5661', '#566370', '#62707d');

/** A number from 0 to 1 that belongs to a place and is always the same. */
function grain(x, y, seed = 0) {
  let n = Math.imul(x + 311 * seed + 1, 374761393) ^ Math.imul(y + 97 * seed + 1, 668265263);
  n = Math.imul(n ^ n >>> 13, 1274126177);
  return ((n ^ n >>> 16) >>> 0) / 2 ** 32;
}
/** Soft spots of this size that go on without a seam after so many pixels. */
function spots(x, y, size, round, seed) {
  const fit = n => ((n % round) + round) % round, a = fit(x) / size, b = fit(y) / size, i = Math.floor(a), j = Math.floor(b);
  const at = (p, q) => grain(p % (round / size), q % (round / size), seed), ease = t => t * t * (3 - 2 * t), u = ease(a - i), v = ease(b - j);
  return (at(i, j) * (1 - u) + at(i + 1, j) * u) * (1 - v) + (at(i, j + 1) * (1 - u) + at(i + 1, j + 1) * u) * v;
}
const pick = (list, t) => list[Math.max(0, Math.min(list.length - 1, Math.floor(t * list.length)))];
const none = [0, 0, 0, 0];

/** A sprite, and how it grows: the border keeps its size and the middle is repeated. */
function sprite(name, w, h, border, pixel) {
  paint('gui/sprites/' + name, w, h, pixel);
  if (border) {
    writeFileSync(assets + 'textures/gui/sprites/' + name + '.png.mcmeta',
      JSON.stringify({ gui: { scaling: { type: 'nine_slice', width: w, height: h, border } } }) + '\n');
  }
}
const drawing = (rows, colours) => (x, y) => colours[rows[y]?.[x]] ?? none;
const sides = n => ({ left: n, right: n, top: 0, bottom: 0 });

// The sheet everything is written on, darker towards its edge.
sprite('parchment', 96, 96, 16, (x, y) => {
  const edge = Math.min(x, y, 95 - x, 95 - y), dark = edge < 16 ? .5 * (1 - edge / 16) ** 2 : 0;
  const t = .5 + .3 * spots(x - 16, y - 16, 16, 64, 1) + .2 * spots(x - 16, y - 16, 4, 64, 2) + .1 * (grain((x + 48) % 64, (y + 48) % 64, 3) - .5);
  return pick(paper, t - dark);
});

// Wood with a groove along it. The corners carry a little flower.
const flower = ['OOOOOOOO', 'OHLLLLWO', 'OLMDDMWO', 'OLDHLDWO', 'OLDLWDWO', 'OLMDDMWO', 'OWWWWWMO', 'OOOOOOOO'];
sprite('frame', 48, 48, 16, (x, y) => {
  const nearX = Math.min(x, 47 - x), nearY = Math.min(y, 47 - y), depth = Math.min(nearX, nearY);
  if (nearX < 8 && nearY < 8) return hex(wood[flower[y < 8 ? y : y - 40][x < 8 ? x : x - 40]]);
  if (depth > 9) return none;
  if (depth > 7) return [20, 11, 6, depth === 8 ? 120 : 55];
  const lying = nearY < nearX, along = lying ? x : y, vein = grain(along >> 2, depth, lying ? 5 : 6) < .28;
  return hex(wood['OLWMDLMO'[depth] === 'W' || 'OLWMDLMO'[depth] === 'M' ? vein ? 'D' : 'OLWMDLMO'[depth] : 'OLWMDLMO'[depth]]);
});

const merlon = ['...OOOOOOOOOO...', '...OHLLLLLLWO...', '...OOWWWWWMOO...', '....OWMMMMMO....', '....OWMMMMMO....'];
const colours = Object.fromEntries(Object.entries(wood).map(([letter, tone]) => [letter, hex(tone)]));
// Battlements, and below them a row of openings with four leaves.
sprite('cornice', 16, 18, null, drawing([...merlon,
  'OOOOOWMMMMMOOOOO', 'LLLLLLLLLLLLLLLL', 'WWWWWWOOOOWWWWWW', 'WMMMMODDDDOMMMMW', 'WMMOOODDDDOOOMMW', 'WMODDMDDDDMDDOMW',
  'WMODDDDLLDDDDOMW', 'WMODDDDLLDDDDOMW', 'WMODDMDDDDMDDLMW', 'WMMOLLDDDDLLLMMW', 'WMMMMODDDDLMMMMW', 'WMMMMMLLLLMMMMMW', 'DDDDDDDDDDDDDDDD'], colours));
sprite('battlement', 16, 6, null, drawing([...merlon, 'OOOOOWMMMMMOOOOO'], colours));

/** Paint or leaf that has come off here and there, most of all at its ends. */
function worn(list, w, h, seed, ends) {
  return (x, y) => {
    const side = Math.min(x, w - 1 - x), rim = Math.min(y, h - 1 - y), n = spots(x - ends, 0, 4, 32, seed + 3), fine = grain(x, y, seed);
    if (side < 3 * grain(0, y >> 1, seed + (x < w / 2 ? 1 : 2)) || rim === 0 && n < .4) return none;
    if (fine < (rim < 2 || side < 6 ? .1 : .002)) return none;
    return pick(list, .38 + .24 * spots(x - ends, y, 8, 32, seed + 4) + .14 * fine - (y > h - 3 ? .22 : 0) + (y < 2 ? .16 : 0));
  };
}
sprite('leaf', 48, 20, sides(8), worn(gold, 48, 20, 11, 8));
sprite('heading', 48, 11, sides(8), worn(slate, 48, 11, 21, 8));

// A ribbon of gold leaf whose ends are lilies.
const lily = ['.......GG.......', '......GGGG......', '......GGGGG.GGGG', '......GGGGGGGGGG', '.......GGGGGGGGG', '........GGGGGGGG',
  '..GG....GGGGGGGG', '.GGGG..GGGGGGGGG', 'GGGGGGGGGGGGGGGG', 'GGGGGGGGGGGGGGGG'];
sprite('ribbon', 64, 20, sides(16), (x, y) => {
  const side = Math.min(x, 63 - x), row = Math.min(y, 19 - y);
  if (side < 16 ? lily[row][side] === '.' : row < 2) return none;
  return pick(gold, .42 + .24 * spots(x - 16, y, 8, 32, 31) + .14 * grain(x, y, 31) - (y > 15 ? .22 : 0) + (y < 4 ? .16 : 0));
});

// Painted boards: red under a title, dark blue under the keys.
const board = (list, seed, line) => (x, y) => {
  const rim = Math.min(y, 21 - y);
  if (rim === 0) return list[0];
  if (rim === 1) return grain(x, y, seed) < .2 ? gold[0] : gold[line];
  return pick(list, .2 + .5 * spots(x - 8, y, 8, 32, seed) + .3 * grain(x, y, seed) - (rim === 2 ? .3 : 0));
};
sprite('title', 48, 22, { left: 8, right: 8, top: 4, bottom: 4 }, board(red, 41, 1));
sprite('bar', 48, 22, { left: 8, right: 8, top: 4, bottom: 4 }, board(navy, 51, 0));

const leaf = { G: gold[3], g: gold[1], d: gold[0] };
sprite('diamond', 7, 7, null, drawing(['...G...', '..GGg..', '.GGGgg.', 'GGG.ggd', '.Gggdd.', '..ggd..', '...d...'], leaf));
// A vine that runs towards the title from its left, and the same from its right.
const vine = [
  '......................................GG........',
  '........GGG..............GGG.........GggG.......',
  '.......Gg.gG............Gg.gG........G..gG...G..',
  '..GG...g....G....GG.....g....G...GG.....g...GgG.',
  '.GggG..G....g...GggG....G....g..GggG....g..Gg.gG',
  '.g..g...Gg..g...g..gG....Gg..g..g..gG..Gg.GG...g',
  '....gG.....Gg......ggG......Gg.....ggGGg...Gg.gG',
  'GGG..ggGGGgg.GG......ggGGGGgg.GG.....gg.....GgG.',
  '..gg....gg...ggG........gg....ggG............G..',
  '................................................'];
sprite('vine_left', 48, 10, null, drawing(vine, leaf));
sprite('vine_right', 48, 10, null, drawing(vine.map(row => [...row].reverse().join('')), leaf));

const cap = ['.KKKKKKKKKK.', 'KFFFFFFFFFFK', 'KFSSSSSSSSBK', ...Array(6).fill('KFSSSSSSSSBK'), 'KBBBBBBBBBBK', 'KEEEEEEEEEEK', '.KKKKKKKKKK.'];
sprite('keycap', 12, 12, 4, drawing(cap, { K: hex('#1c1712'), F: hex('#fffdf4'), S: hex('#e4dfd1'), B: hex('#c0b9a8'), E: hex('#8f8776') }));

// The soft dark under words that have no sheet.
sprite('shade', 48, 48, 20, (x, y) => {
  const far = n => Math.max(0, (20 - Math.min(n, 47 - n)) / 20), t = Math.max(0, 1 - Math.hypot(far(x), far(y)));
  return [8, 6, 5, 128 * t * t * (3 - 2 * t)];
});
