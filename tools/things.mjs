// Builds the dice, the cup, the pouch and the stool: their models and textures. A model fills a cube of 16 units, and two
// pixels lie on each of them, so that a face as large as the cube shows 32 by 32. All sizes here are in these pixels, those of
// the finer pack; the mod itself has half as many, see materials.mjs.
// Run with node tools/things.mjs from the project root.
import { model, odd, sheet } from './assets.mjs';
import {
  badge, bone, BRASS, brass, CUP_LEATHER, half, IRON, LEATHER, leather, LINING, noise, OAK, on, place, quarter, rivet, rope, shade, stitch,
  WALNUT, wood
} from './materials.mjs';
import { Bag, HELD, piece, Thing, turned } from './thing.mjs';

// --- the dice: a cube with a texture for each of its faces ---

const FACE = 32;
const sides = { up: 1, south: 2, east: 3, west: 4, north: 5, down: 6 };
const pips = [[4], [0, 8], [0, 4, 8], [0, 2, 6, 8], [0, 2, 4, 6, 8], [0, 2, 3, 5, 6, 8]];

// The rim is folded into eight equal parts: how far a pixel is from the edge, and from the nearer corner. With half as many
// pixels the pattern is on the very edge. For the large ones it is a picture: the two outer rings, from a corner to the middle.
const dice = {
  ordinary_die: { base: [240, 219, 174], ink: [57, 33, 23] },
  lucky_die: { base: [248, 222, 146], ink: [76, 43, 20], trim: [168, 101, 28],
    few: ['   ##'], cut: (edge, n) => edge === 1 && n >= 12 || edge === 2 && n >= 15 },
  weighted_die: { base: [176, 146, 112], ink: [38, 33, 30], trim: [72, 61, 51],
    few: ['#####', ' #'], cut: (edge, n) => edge === 1 || edge === 2 && n <= 3 },
  favourable_die: { base: [213, 141, 96], ink: [82, 28, 21], trim: [121, 54, 30],
    few: ['## ##'], cut: (edge, n) => edge === 1 && (n <= 6 || n >= 10) },
  even_die: { base: [135, 177, 177], ink: [22, 47, 63], trim: [47, 91, 99],
    few: [' # # '], cut: (edge, n) => edge === 1 && [8, 9, 12, 13].includes(n) },
  odd_die: { base: [180, 196, 134], ink: [42, 60, 30], trim: [69, 103, 49],
    few: ['##   ', ' #'], cut: (edge, n) => edge === 1 && n <= 8 || edge === 2 && n <= 3 },
  pie_die: { base: [242, 179, 93], ink: [99, 46, 16], trim: [156, 79, 22],
    few: ['# # #'], cut: (edge, n) => edge === 1 && n % 4 < 2 }
};
/** With large pixels a side has an odd number of them, so that a pip can be exactly in the middle. */
const LARGE = 9;

function largeDiePixel({ base, ink, trim, few }, face, x, y) {
  const middle = (LARGE - 1) / 2, u = Math.abs(x - middle), v = Math.abs(y - middle), far = Math.max(u, v);
  if (pips[face - 1].some(i => x - middle === (i % 3 - 1) * 2 && y - middle === (Math.floor(i / 3) - 1) * 2)) return face === 1 ? [171, 43, 25] : ink;
  const patterned = few?.[middle - far]?.[middle - Math.min(u, v)] === '#';
  return bone(patterned ? trim : base, x + 40 * face, y, far === middle && !patterned ? -20 : 0);
}

/** Hollows of two by two pixels, and as many between them. */
function smallDiePixel({ base, ink, trim, cut }, face, x, y) {
  const column = x >> 1, row = y >> 1, u = Math.min(column, 15 - column), v = Math.min(row, 15 - row), edge = Math.min(u, v);
  if (pips[face - 1].some(i => (column - 3 >> 1) === i % 3 * 2 && (row - 3 >> 1) === Math.floor(i / 3) * 2)) {
    return shade(face === 1 ? [171, 43, 25] : ink, [-16, 0, 0, 12][(row + 1 & 1) * 2 + (column + 1 & 1)]);
  }
  if (cut?.(edge + 1, 2 * Math.max(u, v) + 1)) return bone(trim, x + 40 * face, y);
  return bone(base, x + 40 * face, y, edge === 0 ? -24 : 0);
}

function diePixel({ base, ink, trim, cut }, face, x, y) {
  if (half) return smallDiePixel({ base, ink, trim, cut }, face, x, y);
  for (const i of pips[face - 1]) {
    const dx = x + .5 - FACE / 2 - (i % 3 - 1) * 9, dy = y + .5 - FACE / 2 - (Math.floor(i / 3) - 1) * 9, far = Math.max(Math.abs(dx), Math.abs(dy));
    // Hollows: in the shade on the side the light comes from.
    if (far < 3 && Math.abs(dx) + Math.abs(dy) < 5) {
      return shade(face === 1 ? [171, 43, 25] : ink, 7 * noise(x, y, face) + (far > 2 ? dx + dy < 0 ? -22 : 13 : 0));
    }
  }
  const u = Math.min(x, FACE - 1 - x), v = Math.min(y, FACE - 1 - y), edge = Math.min(u, v);
  if (cut?.(edge, Math.max(u, v))) return bone(trim, x + 40 * face, y);
  return bone(base, x + 40 * face, y, edge === 0 ? -30 : edge === 1 ? 6 : 0);
}

model('item/die', {
  gui_light: 'side', display: {
    gui: turned([30, 225, 0], .5), ground: turned([0, 30, 0], .18, [0, 1, 0]), fixed: turned([0, 180, 0], .38),
    firstperson_righthand: turned([0, -35, 0], .18, [0, 2.5, 0]), thirdperson_righthand: turned([75, -30, 0], .15, [0, 1, 1])
  }
});

for (const [name, look] of Object.entries(dice)) {
  const at = face => 'farkle:item/' + name + '/' + face, faces = {};
  for (const [side, face] of Object.entries(sides)) {
    faces[side] = { uv: [0, 0, 16, 16], texture: '#' + face };
    const s = sheet(FACE, FACE);
    for (let y = 0; y < FACE; y++) for (let x = 0; x < FACE; x++) s.put(x, y, () => diePixel(look, face, x, y));
    s.save('item/' + name + '/' + face);
    odd('item/' + name + '/' + face, LARGE, (x, y) => largeDiePixel(look, face, x, y));
  }
  model('item/' + name, {
    parent: 'farkle:item/die',
    textures: { particle: at(1), ...Object.fromEntries(Object.values(sides).sort().map(face => [face, at(face)])) },
    elements: [{ from: [0, 0, 0], to: [16, 16, 16], faces }]
  });
}

/** Rings around the middle of a side, from the inside outwards: how far each reaches, and its colour. */
const medal = (dx, dy, rings) => {
  const x = Math.abs(dx), y = Math.abs(dy), far = Math.max(x, y, (x + y) * .74);
  return rings.find(([r]) => far <= r)?.[1];
};

// --- the cup: 24 pixels wide and 32 high, with a rim and a foot that stand out a little ---

{
  const W = 24, H = 32, cup = new Thing('cup', [2, 0, 2], [W, H, W], { side: [0, 0], lining: [24, 0], top: [0, 32], under: [24, 32] });
  cup.layer(0, 4, 0, { up: 'top', down: 'under' });
  cup.walls(4, 28, 0, { stand: -.5 });
  cup.walls(28, 32, 0, { up: 'rim', down: 'under' });
  const dark = shade(CUP_LEATHER, -34);
  cup.paint('side', W, H, (x, y) => {
    const m = Math.min(x, W - 1 - x);
    if (quarter) {
      const c = place(x), r = place(y), side = place(m);
      if (r === 0 || r === 7) return brass(x, y, (r ? [2, 1, 2] : [1, 0, 1])[side]);
      if (side === 0) return leather(dark, x, y);
      const mark = badge(c - 1, r - 2, [' 01 ', '1##1', '1##1', ' 11 '], dark);
      return mark ? shade(mark, 9 * noise(x, y)) : leather(CUP_LEATHER, x, y, r === 1 ? -22 : r === 6 ? 8 : 0);
    }
    if (y < 4 || y > 27) {
      const pin = half ? y % 4 > 1 && (on(m, 2) || on(m, 8)) : (y === 1 || y === 2 || y === 29 || y === 30) && (m === 11 || m === 3 || m === 4);
      return pin ? rivet(x < 12 ? x + 1 : x, y + 1) : brass(x, y, y % 4);
    }
    if (m < 2) return leather(dark, x, y, m ? 7 : -4);
    if (on(y, 6) || on(y, 25)) return stitch(x, y, W);
    const mark = half ? badge((x >> 1) - 3, (y >> 1) - 5, [' 1111 ', '11##11', '1#00#1', '1#00#1', '11##11', ' 1111 '], dark)
      : medal(x - 11.5, y - 15.5, [[1.5, BRASS[1]], [2.5, dark], [4, BRASS[2]], [5, BRASS[3]], [6, dark]]);
    return mark ? shade(mark, 9 * noise(x, y)) : leather(CUP_LEATHER, x, y, y === 4 || y === 5 ? -22 : y === 26 || y === 27 ? 8 : 0);
  });
  cup.paint('lining', W, 28, (x, y) => quarter && y < 4 ? brass(x, y, 2) : y < 4 ? shade(BRASS[2], 8 * noise(x, y) - 17 * y) : leather(LINING, x, y, -2 * y));
  const ring = (x, y) => Math.min(x, y, W - 1 - x, W - 1 - y);
  cup.paint('top', W, W, (x, y) => leather(LINING, x, y, ring(x, y) < 4 ? -48 : -30));
  cup.rim((x, y) => brass(x, y, quarter ? 0 : ring(x, y)));
  cup.paint('under', W, W, (x, y) => ring(x, y) < (quarter ? 4 : 2) ? brass(x, y, quarter ? 2 : 2 + ring(x, y)) : leather(CUP_LEATHER, x, y, -28));
  cup.save();
}

// --- the pouch, tied, loose and with its mouth open: a hem, the cord, a shoulder, the belly and the bottom ---

{
  const W = 28, H = 32, pouch = new Bag('dice_pouch', [1, 0, 1], [W, H, W], {
    side: [0, 0], lining: [28, 0], shut: [0, 32], open: [28, 32], cord: [56, 0], knot: [0, 60], hem: [56, 32], brim: [12, 60]
  });
  const flat = { up: 'shut', down: 'shut' };
  // The cord draws the neck in: how far the shoulder, the neck and the hem are from the outermost leather, and what is cut
  // off the corners of the neck.
  const drawn = (shoulder, neck, hem, cut) => {
    pouch.layer(0, 3, 4, { cut: 4, ...flat });
    pouch.layer(3, 19, 0, { cut: 4, ...flat });
    pouch.layer(19, 22, shoulder, { cut: 4, ...flat });
    pouch.layer(22, 26, neck, { cut, down: 'shut' });
    pouch.floor(27, hem, 2, flat);
    pouch.walls(26, 32, hem, { cut: 2, down: 'shut' });
    pouch.brim(pouch.elements.slice(-4));
    const back = W - neck, front = Math.max(back + 4, W + 1);
    pouch.strand([9, 22, back], [19, 26, back + 3], 'knot');
    for (const x of [7, 19]) {
      pouch.strand([x, 22, back + 2], [x + 2, 24, front]);
      pouch.strand([x, 9, front - 2], [x + 2, 22, front]);
    }
  };

  drawn(3, 8, 5, 2);
  pouch.save(HELD);

  drawn(1, 4, 2, 0);
  pouch.save({}, 'item/loose_pouch');

  pouch.layer(0, 3, 4, { cut: 4, down: 'shut' });
  pouch.floor(3, 0, 4, { up: 'open', down: 'shut' });
  pouch.walls(3, 22, 0, { cut: 4, up: 'open', down: 'shut' });
  pouch.walls(22, 26, 0, { cut: 4, stand: 1, up: 'open', down: 'shut' });
  pouch.walls(26, 32, 0, { cut: 4, stand: 1, up: 'open', down: 'shut' });
  pouch.brim(pouch.elements.slice(-8, -4));
  pouch.strand([9, 22, 29], [19, 26, 31], 'knot');
  for (const x of [7, 19]) pouch.strand([x, 9, 29], [x + 2, 24, 31]);

  const dark = shade(LEATHER, -34);
  pouch.paint('side', W, H, (x, y) => {
    const m = Math.min(x, W - 1 - x), pleat = (m >> 1) % 2;
    if (quarter) {
      const c = place(x), r = place(y), side = place(m);
      if (r === 0) return brass(x, y, side % 2 ? 0 : 1);
      if (r === 1) return rope(m, y, x);
      if (r === 2 || r === 7) return leather(LEATHER, x, y, r === 7 ? -40 : side % 2 ? 4 : -24);
      if (side === 0) return leather(dark, x, y);
      const mark = badge(c - 2, r - 4, [' 1 ', '1#1', ' 2 '], dark);
      return mark ? shade(mark, 9 * noise(x, y)) : leather(LEATHER, x, y);
    }
    if (y < (half ? 2 : 3)) return brass(x, y, y);
    if (y < 6) return leather(LEATHER, x, y, pleat ? -36 : -11);
    if (y < 10) return rope(m, y, x);
    if (y < 13) return leather(LEATHER, x, y, pleat ? -27 : 4);
    if (y > 28) return leather(LEATHER, x, y, -42);
    if (m < 4) return leather(dark, x, y, m === 3 ? 9 : 0);
    if (on(y, 14) || on(y, 27)) return stitch(x, y, W);
    const mark = half ? badge((x >> 1) - 5, (y >> 1) - 9, [' 11 ', '1##1', ' 11 '], dark)
      : medal(x - 13.5, y - 20.5, [[1.5, dark], [3, BRASS[1]], [4, BRASS[2]], [5, dark]]);
    return mark ? shade(mark, 9 * noise(x, y)) : leather(LEATHER, x, y, y > 24 ? -8 : 0);
  });
  pouch.paint('lining', W, H, (x, y) => leather(LINING, x, y, 8 - 2 * y));
  const ring = (x, y) => Math.min(x, y, W - 1 - x, W - 1 - y), corner = (x, y) => Math.max(Math.min(x, W - 1 - x), Math.min(y, W - 1 - y)) < 4;
  pouch.paint('shut', W, W, (x, y) => leather(LEATHER, x, y, 4 - 3 * Math.min(ring(x, y), 9)));
  // The hem at the corners, which it goes around in steps, and the bottom inside.
  pouch.paint('open', W, W, (x, y) => corner(x, y) ? brass(x, y, 1) : leather(LINING, x, y, ring(x, y) < 6 ? -48 : -30));
  pouch.paint('cord', 7, 15, (x, y) => rope(x, y));
  pouch.paint('knot', 10, 4, (x, y) => rope(Math.min(x, 9 - x), y, x));
  pouch.paint('hem', 4, 24, (x, y) => brass(y, x, x % 3 ? 1 : 0));
  pouch.paint('brim', 24, 4, (x, y) => brass(x, y, y % 3 ? 1 : 0));
  pouch.save({}, 'item/open_pouch');
}

// --- the stool: a seat on four legs, and a brass-bound rail for the feet towards the table ---

{
  const W = 32, SEAT = 8, LEG = 30, stool = new Thing('stool', [0, 0, 0], [W, LEG + SEAT, W], {
    top: [0, 0], under: [32, 0], side: [0, 32], leg: [32, 32], rail: [0, 40], brace: [0, 52], cross: [12, 52]
  });
  stool.large = false;
  const put = (from, to, faces) => stool.elements.push({
    from: from.map(v => v / 2), to: to.map(v => v / 2), faces: Object.fromEntries(Object.entries(faces).map(([side, [picture, u, v, w, h]]) => {
      const [s, t] = stool.pictures[picture];
      return [side, piece(s + u, t + v, w, h)];
    }))
  });
  // The grain goes along a beam, whichever way that is.
  const beam = (from, to, along = to[0] - from[0] < to[2] - from[2]) => {
    const [w, h, d] = to.map((v, i) => v - from[i]), flat = [along ? 'cross' : 'brace', 0, 0, w, d];
    put(from, to, { north: ['brace', 0, 0, w, h], south: ['brace', 0, 0, w, h], west: ['brace', 0, 0, d, h], east: ['brace', 0, 0, d, h],
      up: flat, down: flat });
  };
  const edge = ['side', 0, 0, W, SEAT];
  put([0, LEG, 0], [W, LEG + SEAT, W], { up: ['top', 0, 0, W, W], down: ['under', 0, 0, W, W], north: edge, south: edge, west: edge, east: edge });
  for (const x of [2, 22]) for (const z of [3, 21]) {
    put([x, 0, z], [x + 8, LEG, z + 8], { north: ['leg', 0, 0, 8, LEG], east: ['leg', 8, 0, 8, LEG], south: ['leg', 16, 0, 8, LEG],
      west: ['leg', 24, 0, 8, LEG], down: ['leg', 0, LEG - 8, 8, 8] });
  }
  for (const x of [4, 24]) {
    beam([x, 9, 11], [x + 4, 13, 21]);
    beam([x, 15, 0], [x + 4, 19, 3], true);
  }
  beam([10, 9, 23], [22, 13, 27]);
  put([0, 15, -4], [W, 19, 0], { up: ['rail', 0, 0, W, 4], north: ['rail', 0, 4, W, 4], down: ['rail', 0, 8, W, 4], south: ['rail', 0, 4, W, 4],
    west: ['rail', 0, 4, 4, 4], east: ['rail', W - 4, 4, 4, 4] });

  // Three boards of ten pixels with a gap between them.
  const boards = (x, y, by = 0) => {
    const d = Math.min(x, W - 1 - x, y, W - 1 - y), n = Math.floor(x / 11), at = x % 11;
    const gap = at === 10 || half && n === 1 && (at === 0 || at === 9);
    return wood(OAK, y, x, [5, -5, 3][n] + by + (gap ? -34 : d === 0 ? 19 : d === 1 ? 5 : at === 0 ? 8 : 0), n);
  };
  stool.paint('top', W, W, boards);
  stool.paint('under', W, W, (x, y) => boards(x, y, -38));
  stool.paint('side', W, SEAT, (x, y) => wood(OAK, x, y, [19, 5, 0, 0, -4, -8, -18, -30][y], 4));
  stool.paint('leg', 32, LEG, (x, y) => wood(WALNUT, y, x, (x % 8 === 0 || x % 8 === 7 ? -13 : 4) - (y < 3 ? 24 - 6 * y : 0)));
  // A solid bar: lit along its upper edge, in the shade below, with the same rows of pixels all around.
  stool.paint('rail', W, 12, (x, y) => brass(x, y, y === 0 ? 0 : y < 7 ? 1 : 3));
  stool.paint('brace', 12, 4, (x, y) => wood(WALNUT, x, y, y === 3 ? -20 : 0));
  stool.paint('cross', 4, 10, (x, y) => wood(WALNUT, y, x));
  stool.save();

  // A pouch can hang on its side. The peg lies in the middle of a model of its own and shows the wood of the stool.
  beam([11, 14, 14], [21, 18, 18]);
  model('item/stool_peg', { textures: { particle: 'farkle:item/stool', all: 'farkle:item/stool' }, elements: stool.elements });
}

// --- the soft shadow under everything on the board ---

const shadow = sheet(32, 32);
for (let y = 0; y < 32; y++) for (let x = 0; x < 32; x++) {
  const r = Math.hypot(x - 15.5, y - 15.5) / 16;
  if (r < 1) shadow.put(x, y, () => [32, 13, 5], 164 * (1 - r * r) ** 2);
}
shadow.save('entity/contact');
