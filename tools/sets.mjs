// Builds the pouches that lie in chests, each with a cup of the same make: their models and textures. The shapes are those of
// the ordinary ones in things.mjs. Every texture is drawn by hand twice, on the coarse sheet of the mod and on the finer one of
// the pack, and no pixel is left to chance: a colour is a place in a ramp, from the shade (cold) to the light (warm).
// Run with node tools/sets.mjs from the project root.
import assert from 'node:assert/strict';
import { half, quarter } from './materials.mjs';
import { Bag, HELD, Thing } from './thing.mjs';

const cell = p => p >> 1;
/** @param i a place in the ramp; between two of them lies a mixture, which only the finer sheet uses */
const at = (ramp, i) => {
  const p = Math.max(0, Math.min(ramp.length - 1, i)), a = Math.floor(p), t = p - a;
  return t ? ramp[a].map((c, k) => c + (ramp[a + 1][k] - c) * t) : ramp[a];
};
const step = v => Math.round(v * 2) / 2;
const wrap = (v, n) => ((v % n) + n) % n;
/** A picture that repeats, with a digit for each place in the ramp. */
const tile = rows => (u, v) => +rows[wrap(v, rows.length)][wrap(u, rows[0].length)];
const darker = (colour, by) => colour.map((c, i) => c * (1 - by * [1.04, 1, .92][i]));

// --- cloth ---

/** Small cushions of moss, lit from above. */
const moss = tile([
  '23322122',
  '34321123',
  '23222234',
  '12233223',
  '21234321',
  '22123211',
  '32211222',
  '43221233'
]);
/** Scales, four pixels wide and three high, every other row moved by a half. */
const scales = (u, v) => {
  const row = Math.floor(wrap(v, 6) / 3);
  return [[3, 4, 4, 2], [2, 3, 3, 1], [0, 1, 1, 0]][wrap(v, 3)][wrap(u + row * 2, 4)];
};
/** The grain of a hide, running down to the left. */
const hide = tile([
  '21122232',
  '11223332',
  '12233221',
  '22332211',
  '23322112',
  '33221122',
  '32211223',
  '22112233'
]);
/** Quilted: seams that cross and padding between them, lit from above. */
const quilt = (u, v) => {
  const a = wrap(u + v, 6), b = wrap(u - v, 6);
  return !a && !b ? 4 : !a || !b ? 3 : a < 3 && b > 3 ? 1 : a > 3 && b < 3 ? 2 : a > 3 ? 2 : 1;
};

// --- the same cloth on the finer sheet: every shape is drawn anew with twice as many pixels ---

/** Cushions of small leaves, each lit on its upper left. */
const FINE_MOSS = [
  '23443212',
  '34543211',
  '34432123',
  '23321234',
  '12212345',
  '21123443',
  '32112332',
  '43211221'
];
const mossFine = (x, y) => tile(FINE_MOSS)(x + 3 * Math.floor(y / 8), y);
/** Round scales, eight pixels wide and six high. */
const SCALE = [
  [2, 3, 4, 4.5, 4.5, 4, 3, 2],
  [2.5, 3.5, 4, 4, 4, 3.5, 3, 2],
  [2, 3, 3.5, 3.5, 3.5, 3, 2.5, 1.5],
  [1, 2.5, 3, 3, 3, 2.5, 2, .5],
  [0, 1, 2, 2.5, 2.5, 2, .5, 0],
  [1, 0, .5, 1.5, 1, 0, 0, 1.5]
];
const scalesFine = (x, y) => SCALE[wrap(y, 6)][wrap(x + 4 * (Math.floor(wrap(y, 12) / 6)), 8)];
/** Leather with a grain of small pebbles on the folds of the coarse one. */
const hideFine = (x, y) => {
  const fold = (hide(x >> 1, y >> 1) + hide(x + 1 >> 1, y + 1 >> 1)) / 2;
  const pebble = [[-.5, 0, .5, 0], [0, .5, .5, -.5], [-.5, 0, 0, -.5]][wrap(y, 3)][wrap(x + 2 * (Math.floor(y / 3) % 2), 4)];
  return step(fold + pebble);
};
/** Diamonds with a stitched seam between them; the padding swells towards its middle and is lit from above. */
const quiltFine = (x, y) => {
  const a = wrap(x + y, 12), b = wrap(x - y, 12), far = Math.min(a, 12 - a, b, 12 - b);
  if (far === 0) return (a === 0 ? x : x + 1) % 2 ? 4.5 : 3;
  if (far === 1) return .5;
  return step(1 + far * .3 + (a < 6 === b > 6 ? .5 : 0));
};

// --- the ground of the emblems ---

/** Birch bark has dashes that lie; those on one side of the emblem answer those on the other. */
const BARK = {
  10: ['4432112344', '3444444443', '1234444334', '4444444443', '3444444444', '4334444321', '3444444443', '4432112344'],
  8: ['33211233', '34444443', '44444444', '34444443', '34444443', '44444444', '34444443', '33211233']
};
const birch = (u, v, w) => +BARK[w][v][u];
/** Waves, one crest between two others. */
const waves = (u, v) => [[3, 2, 2, 3], [2, 4, 3, 2], [2, 1, 1, 2]][v % 3][wrap(u + (Math.floor(v / 3) % 2) * 2, 4)];
/** A slab with a bevel: the light comes from above. @param inner the picture inside the bevel */
const slab = (inner, light, dark) => (u, v, w, h) => {
  if (v === 0) return light - (u % 4 === 2 ? 1 : 0);
  if (v === h - 1) return dark + (u % 4 === 2 ? 1 : 0);
  if (u === 0) return light - (v % 3 === 2 ? 1 : 0);
  if (u === w - 1) return dark + (v % 3 === 1 ? 1 : 0);
  return inner(u, v);
};
const blackstone = slab(tile(['2332', '2233', '3223', '3322']), 4, 1);
const purpur = slab((u, v) => [2, 2, 3, 3][(u + v) % 4], 4, 1);

/** Bark: long fibres that lie, and thin dashes with soft ends. Each is [row, from, to, tone], counted from the middle. */
const DASHES = [[-3, -10, -7, .5], [-2, -9, -7, 2], [2, 6, 9, .5], [3, 6, 8, 2], [4, -9, -7, 1.5], [-5, 6, 8, 1.5], [-8, -4, -1, 2], [7, 0, 3, 2]];
const birchFine = (x, y, w, h) => {
  const u = x - w / 2, v = y - h / 2;
  for (const [row, from, to, dark] of DASHES) if (v === row && u >= from && u <= to) return dark + (u === from || u === to ? 1 : 0);
  const fibre = Math.floor((u + [0, 3, 1, 5, 2, 6, 4, 7][wrap(y, 8)] + 40) / 5);
  return 4 + [0, .5, 0, -.5][wrap(fibre + 3 * y, 4)];
};
/** Thin crests of waves above a dark trough. */
const wavesFine = (x, y) => {
  const row = Math.floor(y / 5), crest = [2, 1, 0, 0, 0, 1, 2, 2][wrap(x + 4 * (row % 2), 8)], v = y % 5;
  return v === crest ? 4 : v === crest + 1 ? 2.5 : v > crest + 1 ? 1.5 : 2;
};
const slabFine = (inner, light, dark) => (x, y, w, h) => {
  const right = w - 1 - x, below = h - 1 - y, edge = Math.min(x, y, right, below);
  if (edge > 1) return inner(x, y);
  const lit = Math.min(x, y) <= Math.min(right, below);
  return lit ? light - edge * .5 - (x + y) % 6 / 10 : dark + edge * .5;
};
const blackstoneFine = slabFine((x, y) => step((tile(['2332', '2233', '3223', '3322'])(x >> 1, y >> 1) + tile(['2332', '2233', '3223', '3322'])(x + 1 >> 1, y + 1 >> 1)) / 2 + [0, .5, 0, -.5][(x + 2 * y) % 4]), 4.5, .5);
/** Tiles of four by four pixels, each with an edge of its own. */
const purpurFine = slabFine((x, y) => [[3.5, 3, 3, 2], [3, 2.5, 2.5, 1.5], [3, 2.5, 2.5, 1.5], [2, 1.5, 1.5, 1]][y % 4][x % 4], 4.5, .5);

// --- the sets ---

// Each has its emblem three times: mark and picture for the coarse and the fine sheet, and for the large pixels of the other
// pack one for the even width of a cup and one for the odd width of a pouch. A plus there is the frame or the metal.
const SETS = {
  forest: {
    few: [['++HI++', '+JHHI+', '+HHJH+', '++LM++'], ['+HIH+', 'HJHHI', 'HHHJH', '++L++']], bed: 3.5,
    metal: [[74, 32, 34], [118, 54, 44], [164, 82, 58], [204, 116, 78], [234, 156, 108], [252, 200, 152]],
    cloth: [[34, 50, 34], [50, 70, 36], [70, 94, 40], [96, 122, 48], [128, 152, 60], [166, 184, 84]], weave: moss,
    ground: [[84, 74, 70], [138, 126, 116], [184, 174, 160], [210, 202, 188], [232, 226, 212], [248, 244, 234]], panel: birch,
    frame: [[48, 30, 28], [70, 44, 34], [94, 62, 42], [122, 84, 54]], post: [2, 3, 3, 2, 1, 2, 3, 2, 2, 1, 2, 1],
    cord: [[88, 56, 38], [128, 88, 54], [168, 124, 78], [206, 166, 112]], stitch: [[214, 182, 126], [180, 144, 92]],
    bead: [[190, 130, 74], [134, 82, 46], [84, 48, 32]],
    mark: [' HIIH ', 'HJJIIH', 'HJKHHH', 'GHHJKG', ' NMMN ', ' NLLN '],
    clothFine: mossFine, panelFine: birchFine,
    picture: [
      '   HIiiIH   ',
      '  HIiiIIIH  ',
      ' HIJJJIIIHH ',
      'HIJJJJjIIIHH',
      'HIJJJjKIIHHG',
      'HHJjKKHHJJHG',
      'GHHHHHHJJjKG',
      ' GGHHHHHjKG ',
      '  nNggggNn  ',
      '  NMLLMMNn  ',
      '  NLLLMMNn  ',
      '  NLLMMMNn  '
    ],
    paint: { G: [128, 20, 36], H: [172, 32, 38], I: [206, 52, 44], i: [232, 88, 62], J: [255, 249, 236], j: [240, 226, 212], K: [212, 188, 176], L: [240, 216, 172], M: [212, 178, 130], N: [162, 122, 84], n: [122, 88, 64], g: [150, 106, 78] },
    ink: { G: [144, 25, 37], H: [178, 34, 38], I: [218, 64, 50], J: [255, 248, 234], K: [226, 208, 194], L: [234, 206, 160], M: [198, 160, 114], N: [146, 106, 74] }
  },
  ocean: {
    few: [['J JJ J', 'I II I', ' HIIH ', '  LM  '], ['J J J', 'I I I', ' HIH ', '+ L +']], bed: 1.5,
    hoops: [[6, 8], [24, 26]],
    metal: [[24, 54, 64], [42, 88, 92], [70, 128, 120], [108, 170, 152], [152, 206, 184], [190, 232, 208]],
    cloth: [[16, 48, 78], [24, 70, 102], [34, 96, 126], [52, 126, 148], [84, 160, 172], [132, 196, 196]], weave: scales,
    ground: [[11, 26, 50], [16, 38, 64], [24, 54, 82], [36, 74, 102], [54, 100, 124]], panel: waves,
    post: [3, 4, 3, 3, 2, 3, 3, 2, 2, 3, 2, 2], cord: [[130, 112, 98], [176, 158, 134], [216, 202, 174], [246, 238, 216]], rope: true,
    bead: [[255, 253, 246], [220, 214, 226], [164, 160, 186]],
    mark: ['J JJ I', 'I II H', 'I IH H', 'HIIHHG', '  KL  ', '  LM  '],
    clothFine: scalesFine, panelFine: wavesFine,
    picture: [
      ' w   wJ   J ',
      'wJ  JwJI  JI',
      'wJ  IwJH  JI',
      'JI   wJ   IH',
      'JI   JI   IH',
      'JI   JI   HH',
      'IJI  JI  IHH',
      ' IIIIJIIHHG ',
      '  GHHIIHGG  ',
      '    KLMO    ',
      '     LM     ',
      '     LO     '
    ],
    paint: { w: [232, 255, 244], J: [200, 244, 224], I: [146, 218, 196], H: [92, 180, 164], G: [50, 128, 124], K: [240, 230, 206], L: [216, 202, 174], M: [176, 158, 134], O: [134, 116, 102] },
    ink: { G: [50, 128, 124], H: [92, 180, 164], I: [146, 218, 196], J: [204, 246, 226], K: [216, 202, 174], L: [176, 158, 134], M: [134, 116, 102] }
  },
  nether: {
    few: [['+ GG +', '+GHHG+', '+HJJH+', '+ KK +'], ['  G  ', ' GHG ', 'GHJHG', ' JKJ ']], bed: 1,
    posts: true,
    metal: [[96, 46, 22], [146, 84, 26], [198, 132, 34], [238, 182, 48], [252, 214, 82], [255, 234, 122]],
    cloth: [[58, 12, 24], [84, 18, 28], [112, 27, 32], [142, 42, 38], [174, 64, 48], [204, 94, 62]], weave: hide,
    ground: [[21, 17, 25], [32, 27, 37], [46, 41, 53], [65, 59, 74], [90, 83, 100]], panel: blackstone,
    post: [4, 5, 4, 3, 3, 4, 4, 3, 2, 3, 3, 2], cord: [[30, 26, 34], [54, 48, 60], [82, 76, 92], [116, 110, 128]],
    stitch: [[250, 200, 70], [214, 156, 50]], bead: [[255, 240, 150], [240, 184, 52], [166, 102, 30]],
    mark: ['  GG  ', 'G HH G', 'GHIIHG', 'HIJJIH', 'HJKKJH', ' HJJH '],
    clothFine: hideFine, panelFine: blackstoneFine,
    picture: [
      '     GG     ',
      '    GggG    ',
      'G   GHHG   G',
      'GG GgHHgG GG',
      'GgGGHhhHGGgG',
      'GgHGHIIHGHgG',
      'gHHhIiiIhHHg',
      'gHhIiJJiIhHg',
      'HhIiJjjJiIhH',
      'HhIJjKKjJIhH',
      ' HhIJKKJIhH ',
      '  HhIJJIhH  '
    ],
    paint: { G: [176, 40, 22], g: [208, 66, 22], H: [232, 94, 26], h: [244, 124, 32], I: [252, 152, 40], i: [255, 180, 60], J: [255, 206, 84], j: [255, 228, 130], K: [255, 246, 194] },
    ink: { G: [188, 48, 22], H: [234, 96, 26], I: [252, 152, 40], J: [255, 206, 84], K: [255, 246, 194] }
  },
  end: {
    few: [['+HJJH+', '+KLLK+', '+KLLK+', '+HIIH+'], ['+HHH+', 'HKLKH', 'HKLKH', '+GGG+']], bed: 2.5,
    posts: true,
    metal: [[84, 74, 78], [126, 118, 92], [170, 164, 116], [208, 206, 152], [234, 238, 186], [250, 254, 220]],
    cloth: [[27, 17, 47], [40, 27, 67], [56, 39, 90], [76, 55, 116], [102, 78, 146], [134, 108, 178]], weave: quilt,
    ground: [[92, 58, 98], [122, 82, 126], [148, 106, 150], [172, 128, 172], [198, 158, 196]], panel: purpur,
    post: [4, 4, 3, 4, 3, 3, 4, 3, 2, 3, 2, 2], cord: [[104, 62, 114], [146, 98, 152], [190, 142, 192], [228, 190, 226]],
    stitch: [[216, 174, 216], [180, 134, 184]], bead: [[140, 230, 206], [48, 148, 130], [12, 78, 72]],
    mark: [' GHHG ', 'GIJJIG', 'HKLLKH', 'HKMMKH', 'GIIIIG', ' GHHG '],
    clothFine: quiltFine, panelFine: purpurFine,
    picture: [
      '   FGGGGF   ',
      ' FGHhiihHGF ',
      ' GHIiJJiIHG ',
      'GHIiJjjJiIHG',
      'GhIjKLLKjIhG',
      'HhJKLLLLKJhH',
      'HhJKLMMLKJhH',
      'GhIjKMMKjIhG',
      'GHIiJjjJiIHG',
      ' GHIiiiiIHG ',
      ' FGHhIIhHGF ',
      '   FGGGGF   '
    ],
    paint: { F: [9, 36, 44], G: [14, 50, 56], H: [26, 78, 76], h: [34, 96, 88], I: [44, 116, 100], i: [62, 140, 112], J: [84, 164, 124], j: [122, 196, 130], K: [178, 230, 138], L: [7, 14, 24], M: [22, 44, 52] },
    ink: { G: [14, 50, 56], H: [26, 78, 76], I: [44, 116, 100], J: [84, 164, 124], K: [170, 224, 134], L: [9, 18, 28], M: [24, 44, 52] }
  }
};

// --- how a set is worn by both of its things ---

/** A rim or a foot, brightest where the light glides over it; its lower edge is beaded. */
const rim = (look, c, row, wide) => {
  const m = Math.min(c, wide - 1 - c);
  return at(look.metal, row ? [2, 1, 1, 2, 2, 1, 1][m] : [3, 4, 5, 5, 4, 3, 4][m]);
};
/** Ten pixels: three stitches with the cloth between them, or a rope that goes round. */
const line = (look, u, v) => {
  if (look.rope) return at(look.cord, [3, 2, 1, 2][wrap(u + v, 4)]);
  return u % 3 ? look.stitch[u % 3 - 1] : at(look.cloth, 1);
};
const rope = (look, u, v) => at(look.cord, [3, 2, 0, 1][wrap(u + v, 4)]);

/**
 * The panel with the emblem in its very middle and brackets of metal in its corners. The ground is darker around the emblem.
 */
const panel = (look, wide, high) => {
  const { mark, ink } = look, left = (wide - mark[0].length) / 2, top = (high - mark.length) / 2;
  assert(Number.isInteger(left) && Number.isInteger(top), 'between two pixels');
  const outline = row => row.replace(/\S/g, '#');
  for (const row of mark) assert.equal([...outline(row)].reverse().join(''), outline(row));
  const drawn = (u, v) => (mark[v - top]?.[u - left] ?? ' ') !== ' ';
  return (u, v) => {
    if (drawn(u, v)) return ink[mark[v - top][u - left]];
    const a = Math.min(u, wide - 1 - u), b = Math.min(v, high - 1 - v), below = v > b;
    if (a + b < 2) return look.frame ? at(look.frame, below ? 1 : 2) : at(look.metal, below ? 2 : 3);
    const near = [[1, 0], [-1, 0], [0, 1], [0, -1]].some(([s, t]) => drawn(u + s, v + t));
    return at(look.ground, look.panel(u, v, wide, high) - (near ? 1 : 0));
  };
};
// --- the same on the finer sheet ---

/** Lit along its upper edge, with two glints; below it a row of beads. */
const rimFine = (look, x, y, wide) => {
  const m = Math.min(x, wide - 1 - x), glint = [3, 3.5, 4, 4.5, 5, 5, 5, 4.5, 4, 3.5, 3.5, 4, 4, 4][m];
  if (y < 2) return at(look.metal, glint - y);
  return at(look.metal, [[1.5, 3, 2.5, 1], [.5, 2, 1.5, 0]][y - 2][x % 4]);
};
/** Two strands of four pixels that wind around each other. @param edge 0 on the outermost rows */
const ropeFine = (look, x, y, edge = 1) => at(look.cord, [3, 2.5, 1.5, 0][wrap(x + y, 4)] - (edge ? 0 : .5));
/** Slanting stitches: each comes out of one hole and goes into the next. */
const lineFine = (look, x, y, ground) => {
  if (look.rope) return at(look.cord, [3, 2.5, 1.5, 1][wrap(x + y, 4)]);
  const k = x % 6, low = y & 1, from = low ? 2 : 3;
  if (k < from || k > from + 2) return at(look.cloth, low && k === 5 || !low && k === 2 ? 0 : ground);
  return at([look.stitch[0], look.stitch[1], darker(look.stitch[1], .28)], (k - from) * .5 + low * .5);
};
/** Folds, eight pixels from one to the next. */
const FOLD = [2, 3, 3, 2.5, 2, 1.5, 1, 1.5];
const panelFine = (look, wide, high) => {
  const { picture, paint } = look, left = (wide - 12) / 2, top = (high - 12) / 2;
  const outline = row => row.replace(/\S/g, '#');
  picture.forEach((row, i) => { assert.equal(row.length, 12); assert.equal([...outline(row)].reverse().join(''), outline(row)); assert([...row].every(c => c === ' ' || paint[c]), row); });
  const drawn = (x, y) => (picture[y - top]?.[x - left] ?? ' ') !== ' ';
  const near = (x, y, far) => { for (let v = -far; v <= far; v++) for (let u = -far; u <= far; u++) if (Math.abs(u) + Math.abs(v) <= far && drawn(x + u, y + v)) return true; };
  return (x, y) => {
    if (drawn(x, y)) return paint[picture[y - top][x - left]];
    const a = Math.min(x, wide - 1 - x), b = Math.min(y, high - 1 - y), below = y > b, k = a + b;
    // The brackets cut the corners off, so that a round field is left; their inner edge lies in the shade.
    if (k < 5) return look.frame ? at(look.frame, (below ? 1 : 2) + [.75, .5, .25, 0, -1][k]) : at(look.metal, (below ? 2 : 3) + [.75, .5, .25, 0, -1.5][k]);
    return at(look.ground, look.panelFine(x, y, wide, high) - (near(x, y, 1) ? 1.5 : near(x, y, 2) ? .5 : 0) - (k === 5 && !below ? .5 : 0));
  };
};
const postFine = (look, x, row) => {
  const tone = look.post[Math.min(11, row >> 1)], next = look.post[Math.min(11, row + 1 >> 1)];
  return at(look.frame ?? look.metal, (tone + next) / 2 + (x ? -.5 : .5));
};
const insideFine = (look, x, y, deep) => darker(at(look.cloth, look.clothFine(x, y)), Math.min(.62, .3 + .015 * deep));

const inside = (look, c, r, deep) => darker(at(look.cloth, look.weave(c, r)), Math.min(.62, .3 + .03 * deep));

// --- and with large pixels, four of the fine ones wide ---

const large = p => p >> 2;
/** The metal around an opening, along one of its sides. */
const tinyBrim = (look, p, wide) => at(look.metal, [5, 4, 5, 4][Math.min(p, wide - 1 - p)]);
const tinyRope = (look, u, v) => at(look.cord, (u + v) % 2 ? 1 : 3);
/** @param c counted from the left edge of the picture, @param frame the metal or the wood at this height */
const tinyMark = (look, picture, c, r, frame) => {
  const mark = picture[r][c];
  return mark === '+' ? frame : look.ink[mark] ?? at(look.ground, look.bed + ((c + r) % 2 ? 0 : .5));
};

function cupOf(name, look) {
  const W = 24, H = 32, cup = new Thing(name + '_cup', [2, 0, 2], [W, H, W], { side: [0, 0], lining: [24, 0], top: [0, 32], under: [24, 32] });
  cup.layer(0, 4, 0, { up: 'top', down: 'under' });
  cup.walls(4, 28, 0, { stand: -.5 });
  cup.walls(28, 32, 0, { up: 'rim', down: 'under' });
  // Thin plates that lie on the leather, as far out as the rim: hoops around it or posts on its corners.
  const plate = (x, z, wide, deep, low, high, faces) => cup.box([x, low, z], [x + wide, high, z + deep],
    Object.fromEntries(faces.map(side => [side, side === 'up' || side === 'down' ? 'rim' : 'side'])));
  for (const [low, high] of look.hoops ?? []) {
    plate(0, 0, W, .5, low, high, ['north', 'west', 'east', 'up', 'down']);
    plate(0, W - .5, W, .5, low, high, ['south', 'west', 'east', 'up', 'down']);
    plate(0, .5, .5, W - 1, low, high, ['west', 'up', 'down']);
    plate(W - .5, .5, .5, W - 1, low, high, ['east', 'up', 'down']);
  }
  if (look.posts) for (const far of [0, 1]) for (const back of [0, 1]) {
    plate(far * (W - 2), back * (W - .5), 2, .5, 4, 28, [back ? 'south' : 'north', 'west', 'east']);
    plate(far * (W - .5), back ? W - 2 : .5, .5, 1.5, 4, 28, [far ? 'east' : 'west', back ? 'north' : 'south']);
  }
  const ground = panel(look, 10, 8), groundFine = panelFine(look, 20, 16);
  const paint = (picture, w, h, colour, fine, tiny) =>
    cup.paint(picture, w, h, (x, y) => quarter ? tiny(large(x), large(y)) : half ? colour(cell(x), cell(y)) : fine(x, y));
  paint('side', W, H, (c, r) => {
    const edge = c === 0 || c === 11, band = r === 3 || r === 12;
    if (r < 2 || r > 13) return rim(look, c, r & 1, 12);
    if (band && look.rope) return line(look, c, r);
    if (edge) return at(look.frame ?? look.metal, look.post[r - 2]);
    if (band) return line(look, c - 1, r);
    if (r === 2 || r === 13) return at(look.cloth, (r === 2 ? 1 : 2) + [0, 1, 1, 0][(c + 1) % 4]);
    return ground(c - 1, r - 4);
  }, (x, y) => {
    const m = Math.min(x, W - 1 - x), band = y >> 1 === 3 || y >> 1 === 12;
    if (y < 4 || y > 27) return rimFine(look, x, y % 4, W);
    if (band && look.rope) return lineFine(look, x, y);
    if (m < 2) return postFine(look, x % 2, y - 4);
    if (band) return lineFine(look, x - 2, y, y < 16 ? 1 : 1.5);
    if (y < 6 || y > 25) return at(look.cloth, FOLD[(x + 3) % 8] * .5 + (y < 6 ? y === 4 ? 0 : .5 : 1));
    return groundFine(x - 2, y - 8);
  }, (c, r) => {
    const m = Math.min(c, 5 - c), frame = at(look.frame ?? look.metal, [0, 3, 3, 2, 3, 2, 2][r]);
    if (r === 0 || r === 7) return at(look.metal, (r ? [2, 1, 2] : [4, 5, 4])[m]);
    if (r > 1 && r < 6) return tinyMark(look, look.few[0], c, r - 2, frame);
    if (look.rope) return tinyRope(look, c, r);
    return m === 0 ? frame : at(look.cloth, r === 1 ? 1 : 2);
  });
  paint('lining', W, 28, (c, r) => r < 2 ? at(look.metal, [2, 1][r] + (c % 4 === 1 ? 1 : 0)) : inside(look, c, r, r),
    (x, y) => y < 4 ? at(look.metal, [2.5, 2, 1.5, .5][y] + (x % 8 === 2 || x % 8 === 3 ? .5 : 0)) : insideFine(look, x, y, y),
    (c, r) => r ? inside(look, c, r, 2 * r) : at(look.metal, c % 2 ? 1 : 2));
  const ring = (c, r) => Math.min(c, r, 11 - c, 11 - r), tinyRing = (c, r) => Math.min(c, r, 5 - c, 5 - r);
  const brim = (c, r) => at(look.metal, [5, 5, 4, 4, 5, 5][Math.max(...[c, r].map(p => Math.min(p, 11 - p)))]);
  const ringFine = (x, y) => Math.min(x, y, W - 1 - x, W - 1 - y), along = (x, y) => Math.max(Math.min(x, W - 1 - x), Math.min(y, W - 1 - y));
  const brimFine = p => [5, 5, 5, 4.5, 4.5, 4, 4, 4, 4.5, 4.5, 5, 5, 5, 5][p];
  paint('top', W, W, (c, r) => inside(look, c, r, ring(c, r) < 2 ? 10 : 7), (x, y) => insideFine(look, x, y, ringFine(x, y) < 4 ? 20 : 14),
    (c, r) => inside(look, c, r, tinyRing(c, r) ? 7 : 10));
  cup.rim((x, y) => quarter ? tinyBrim(look, Math.max(Math.min(large(x), 5 - large(x)), Math.min(large(y), 5 - large(y))), 6)
    : half ? brim(cell(x), cell(y)) : at(look.metal, brimFine(along(x, y)) - ringFine(x, y)), !!look.hoops);
  paint('under', W, W, (c, r) => ring(c, r) ? at(look.cloth, look.weave(c, r) - 1) : at(look.metal, [1, 2][(c + r) % 4 >> 1]),
    (x, y) => ringFine(x, y) > 1 ? at(look.cloth, look.clothFine(x, y) - 1) : at(look.metal, [1.5, 2.5, 2, 1][(x + y) % 4] - ringFine(x, y) * .5),
    (c, r) => tinyRing(c, r) ? at(look.cloth, look.weave(c, r) - 1) : at(look.metal, (c + r) % 2 ? 1 : 2));
  cup.save();
}

function pouchOf(name, look) {
  const W = 28, H = 32, pouch = new Bag(name + '_pouch', [1, 0, 1], [W, H, W], {
    side: [0, 0], lining: [28, 0], shut: [0, 32], open: [28, 32], cord: [56, 0], bead: [56, 16], knot: [0, 60], hem: [56, 32], brim: [12, 60]
  });
  const flat = { up: 'shut', down: 'shut' };
  // The ends of the cord hang above the picture, each with a bead.
  const ends = front => {
    for (const x of [7, 19]) pouch.strand([x - 1, 18, front - 3], [x + 3, 22, front + 1], 'bead');
  };
  // All of it on even places, so that every pixel of the coarse sheet is whole.
  const drawn = (shoulder, neck, hem, cut) => {
    pouch.layer(0, 2, 4, { cut: 4, ...flat });
    pouch.layer(2, 20, 0, { cut: 4, ...flat });
    pouch.layer(20, 22, shoulder, { cut: 4, ...flat });
    pouch.layer(22, 26, neck, { cut, down: 'shut' });
    pouch.floor(27, hem, 2, flat);
    pouch.walls(26, 32, hem, { cut: 2, down: 'shut' });
    pouch.brim(pouch.elements.slice(-4));
    const back = W - neck, front = Math.max(back + 4, W + 1);
    pouch.strand([9, 22, back], [19, 26, back + 3], 'knot');
    for (const x of [7, 19]) pouch.strand([x, 22, back + 2], [x + 2, 24, front]);
    ends(front);
  };
  drawn(4, 8, 6, 2);
  pouch.save(HELD, 'item/' + name + '_pouch', 'item/set_pouch');
  drawn(2, 4, 2, 0);
  pouch.save({}, 'item/' + name + '_loose_pouch', 'item/set_loose_pouch');

  pouch.layer(0, 2, 4, { cut: 4, down: 'shut' });
  pouch.floor(2, 0, 4, { up: 'open', down: 'shut' });
  pouch.walls(2, 22, 0, { cut: 4, up: 'open', down: 'shut' });
  pouch.walls(22, 26, 0, { cut: 4, stand: 1, up: 'open', down: 'shut' });
  pouch.walls(26, 32, 0, { cut: 4, stand: 1, up: 'open', down: 'shut' });
  pouch.brim(pouch.elements.slice(-8, -4));
  pouch.strand([9, 22, 29], [19, 26, 31], 'knot');
  for (const x of [7, 19]) pouch.strand([x, 22, 29], [x + 2, 24, 31]);
  ends(31);

  const ground = panel(look, 8, 8), groundFine = panelFine(look, 16, 16);
  const paint = (picture, w, h, colour, fine, tiny) =>
    pouch.paint(picture, w, h, (x, y) => quarter ? tiny(large(x), large(y)) : half ? colour(cell(x), cell(y)) : fine(x, y));
  paint('side', W, H, (c, r) => {
    const m = Math.min(c, 13 - c);
    if (r < 2) return rim(look, c, r, 14);
    if (r === 15) return rim(look, c, 1, 14);
    // The cord gathers the cloth: a fold every four pixels, in the shade above it and in the light below.
    if (r === 2 || r === 5) return at(look.cloth, [3, 2, 1, 2][wrap(c + 1, 4)] - (r === 2 ? 1 : -1));
    if (r < 5) return rope(look, c, r);
    if (m < 2) return at(look.cloth, Math.max(1, Math.min(3, look.weave(c, r)) - m));
    if (r === 6) return line(look, c - 2, r);
    if (m === 2) return at(look.frame ?? look.metal, look.post[r - 5]);
    return ground(c - 3, r - 7);
  }, (x, y) => {
    const m = Math.min(x, W - 1 - x);
    if (y < 4) return rimFine(look, x, y, W);
    if (y > 29) return rimFine(look, x, y - 28, W);
    if (y < 6) return at(look.cloth, FOLD[(x + 2) % 8] - (y === 4 ? 1.5 : 1));
    if (y < 10) return ropeFine(look, x, y, y > 6 && y < 9);
    if (y < 12) return at(look.cloth, FOLD[(x + 2) % 8] + (y === 10 ? 0 : 1));
    if (m < 4) return at(look.cloth, Math.max(1, Math.min(4, look.clothFine(x, y))) - (m === 3 ? 1 : m === 2 ? .5 : 0));
    if (y < 14) return lineFine(look, x - 4, y, 1);
    if (m < 6) return postFine(look, x % 2, y - 10);
    return groundFine(x - 6, y - 14);
  }, (c, r) => {
    const m = Math.min(c, 6 - c);
    if (r === 0 || r === 7) return at(look.metal, (r ? [2, 1, 2, 1] : [4, 5, 4, 5])[m]);
    if (r === 1) return tinyRope(look, m, r);
    if (r === 2) return at(look.cloth, m % 2 ? 3 : 1);
    if (m === 0) return at(look.cloth, Math.max(1, Math.min(3, look.weave(c, r))));
    return tinyMark(look, look.few[1], c - 1, r - 3, at(look.frame ?? look.metal, r === 3 ? 3 : 1));
  });
  paint('lining', W, H, (c, r) => r < 2 ? at(look.metal, [2, 1][r] + (c % 4 === 1 ? 1 : 0)) : inside(look, c, r, r),
    (x, y) => y < 4 ? at(look.metal, [2.5, 2, 1.5, .5][y] + (x % 8 === 2 || x % 8 === 3 ? .5 : 0)) : insideFine(look, x, y, y),
    (c, r) => r ? inside(look, c, r, 2 * r) : at(look.metal, c % 2 ? 1 : 2));
  const tinyRing = (c, r) => Math.min(c, r, 6 - c, 6 - r), tinyCorner = (c, r) => Math.max(Math.min(c, 6 - c), Math.min(r, 6 - r)) === 0;
  const ringFine = (x, y) => Math.min(x, y, W - 1 - x, W - 1 - y), cornerFine = (x, y) => Math.max(Math.min(x, W - 1 - x), Math.min(y, W - 1 - y)) < 4;
  const brimFine = p => [5, 5, 5, 4.5, 4.5, 4, 4, 4, 4.5, 4.5, 5, 5][Math.min(p, 23 - p)];
  const ring = (c, r) => Math.min(c, r, 13 - c, 13 - r), corner = (c, r) => Math.max(Math.min(c, 13 - c), Math.min(r, 13 - r)) < 2;
  paint('shut', W, W, (c, r) => at(look.cloth, look.weave(c, r) + (ring(c, r) === 0 ? 1 : ring(c, r) > 3 ? -1 : 0)),
    (x, y) => at(look.cloth, look.clothFine(x, y) + (ringFine(x, y) === 0 ? 1 : ringFine(x, y) === 1 ? .5 : ringFine(x, y) > 7 ? -1 : 0)),
    (c, r) => at(look.cloth, look.weave(c, r) + (tinyRing(c, r) ? 0 : .5)));
  paint('open', W, W, (c, r) => corner(c, r) ? at(look.metal, 4) : inside(look, c, r, ring(c, r) < 3 ? 10 : 7),
    (x, y) => cornerFine(x, y) ? at(look.metal, (x + y) % 2 ? 4 : 4.5) : insideFine(look, x, y, ringFine(x, y) < 6 ? 20 : 14),
    (c, r) => tinyCorner(c, r) ? at(look.metal, 4) : inside(look, c, r, tinyRing(c, r) < 2 ? 10 : 7));
  const twist = (c, r) => tinyRope(look, c, r);
  paint('cord', 8, 16, (c, r) => rope(look, c, r), (x, y) => ropeFine(look, x, y), twist);
  paint('bead', 4, 4, (c, r) => look.bead[c + r], (x, y) => at(look.bead, [[.5, 0, .5, 1], [0, 0, .5, 1.5], [.5, .5, 1, 2], [1, 1.5, 2, 2]][y][x]),
    () => at(look.bead, .7));
  paint('knot', 10, 4, (c, r) => rope(look, c, r), (x, y) => ropeFine(look, x, y, y > 0 && y < 3), twist);
  paint('hem', 4, 24, (c, r) => at(look.metal, [5, 5, 4, 4, 5, 5][Math.min(r, 11 - r)]), (x, y) => at(look.metal, brimFine(y) - (x % 3 ? 1 : 0)),
    (c, r) => tinyBrim(look, r, 6));
  paint('brim', 24, 4, (c, r) => at(look.metal, [5, 5, 4, 4, 5, 5][Math.min(c, 11 - c)]), (x, y) => at(look.metal, brimFine(x) - (y % 3 ? 1 : 0)),
    c => tinyBrim(look, c, 6));
  pouch.save({}, 'item/' + name + '_open_pouch', 'item/set_open_pouch');
}

for (const [name, look] of Object.entries(SETS)) {
  cupOf(name, look);
  pouchOf(name, look);
}
