// Paints the stranger: one pixel for each of the model, short ramps of shades, no gradients.
// Run with node tools/ghost.mjs from the project root. The places belong to Stranger.shape().
import { chance, sheet, stencil } from './png.mjs';

const cloth = [[24, 44, 72], [36, 66, 100], [52, 92, 130], [72, 122, 160], [98, 156, 190], [136, 196, 218], [190, 232, 242]];
const skin = [[104, 140, 154], [130, 168, 180], [156, 194, 203], [182, 216, 223], [210, 236, 240]];
const iron = [[34, 42, 54], [58, 70, 84], [88, 104, 118], [130, 148, 160]];
const bone = [[28, 62, 90], [54, 102, 134], [84, 144, 176], [122, 184, 210], [162, 216, 234], [206, 242, 252]];
const dark = [[6, 9, 15], [10, 16, 25], [15, 25, 37]];
const shine = [205, 255, 255];

const body = sheet(128, 128), lights = sheet(128, 128), mist = sheet(48, 24);
const roll = chance(11);
const within = (shade, ramp) => ramp[Math.max(0, Math.min(ramp.length - 1, shade))];
const dots = (list, colour, on = body) => list.forEach(([x, y]) => on.put(x, y, colour));

const FOLDS = [0, 1, 0, -1, 0, 0, 1, 1, 0, -1, 0, 1];
const TEETH = [0, 1, 2, 1, 0, 0, 1, 3, 2, 0, 1, 2, 3, 1];

// One side of cloth. base: its shade; shift: where its folds begin; rag: how long the teeth of its lower edge are;
// hem: a sewn trim this far from the end; top: a light upper edge.
function side(x, y, w, h, { base = 3, shift = 0, rag = 0, hem = 0, top = false } = {}) {
  for (let i = 0; i < w; i++) {
    const long = h - Math.floor(TEETH[(i + shift + x) % 14] * rag / 3 + .5);
    for (let j = 0; j < long; j++) {
      let s = base + FOLDS[(i + shift) % 12];
      if (i === 0 || i === w - 1) s--;
      if (top && j === 0) s++;
      if (j / (h - 1 || 1) > .55) s--;
      if (j === long - 1) s--;
      if (roll(60) === 0) s += roll(2) ? 1 : -1;
      body.put(x + i, y + j, within(s, cloth.slice(0, 6)));
    }
    if (hem) body.put(x + i, y + h - hem, cloth[(i + shift) % 4 === 1 ? 6 : 5]);
  }
}

// The four sides of a box as the game unfolds it, and with shut its top as well.
function box(u, v, w, h, d, { shut = false, ...how } = {}) {
  [[u, d], [u + d, w], [u + d + w, d], [u + 2 * d + w, w]].forEach(([x, wide], n) => side(x, v + d, wide, h, { ...how, shift: 5 * n }));
  if (shut) side(u + d, v, w, d, { base: (how.base ?? 3) + 1 });
}

function patch(x, y, w, h) {
  for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) {
    const edge = i === 0 || j === 0 || i === w - 1 || j === h - 1;
    body.put(x + i, y + j, cloth[edge ? (i + j) % 2 ? 5 : 2 : 4]);
  }
}

function hole(x, y) {
  dots([[-1, 0], [2, 0], [0, -1], [1, -1], [0, 1], [1, 2], [2, 1], [-1, 1]].map(([i, j]) => [x + i, y + j]), cloth[1]);
  body.clear(x, y, 2, 1);
  body.clear(x + 1, y + 1, 1, 1);
}

// --- the hood, with its opening, a seam along the top and a tip in three pieces ---
box(0, 0, 10, 11, 10, { shut: true, top: true });
body.clear(20, 0, 10, 10);
[99, 99, 4, 3, 2, 1, 1, 1, 1, 1, 2].forEach((edge, j) => {
  if (edge > 9) return;
  body.clear(10 + edge, 10 + j, 10 - 2 * edge, 1);
  dots([[9 + edge, 10 + j], [20 - edge, 10 + j]], cloth[5]);
});
dots([[14, 11], [15, 11]], cloth[5]);
for (let x = 2; x <= 7; x++) body.put(x, 14 + x % 2, cloth[1]);
patch(33, 13, 4, 4);
hole(24, 16);
box(40, 0, 4, 1, 9, { shut: true, base: 4 });
for (let i = 0; i <= 8; i++) body.put(49 + i % 4, i, cloth[i % 3 ? 4 : 2]);
box(40, 10, 10, 2, 1, { shut: true, base: 4 });
for (let i = 0; i <= 9; i++) body.put(41 + i, 12, cloth[i % 3 === 1 ? 5 : 4]);
for (let i = 0; i <= 9; i++) body.put(41 + i, 11, cloth[5]);
for (const u of [62, 66]) {
  box(u, 10, 1, 9, 1, { shut: true, base: 4 });
  for (let j = 0; j <= 8; j++) body.put(u + 1, 11 + j, cloth[j % 3 === 1 ? 5 : 4]);
}
box(66, 0, 7, 7, 3, { shut: true });
box(86, 0, 5, 5, 3, { shut: true, base: 2 });
box(102, 0, 3, 3, 4, { shut: true, base: 2 });
body.clear(69, 3, 7, 7);
body.clear(89, 3, 5, 5);
body.clear(106, 4, 3, 3);
side(79, 3, 7, 7);
side(97, 3, 5, 5, { base: 2 });
side(113, 4, 3, 3, { base: 1 });

// --- the darkness in it, deeper towards the middle; what little can be seen comes from the eyes ---
for (let j = 8; j <= 16; j++) for (let i = 0; i <= 23; i++) body.put(i, 21 + j, dark[0], i < 8 || i > 15 ? 90 : 255);
for (let j = 0; j <= 8; j++) for (let i = 0; i <= 7; i++) body.put(8 + i, 29 + j, dark[i === 0 || i === 7 || j === 8 ? 1 : 0]);
stencil(['........', '........', '.aa..aa.', 'abba.abb', 'abbaabba', '.aa..aa.', '........', '.a.aa.a.', '........'],
  (x, y, c) => lights.put(8 + x, 29 + y, c === 'a' ? [7, 24, 30] : [15, 46, 55]));
stencil(['bc.', '.cc'], (x, y, c) => {
  const colour = c === 'b' ? [70, 170, 190] : shine;
  lights.put(32 + x, 21 + y, colour);
  lights.put(40 - x, 21 + y, colour);
});

// --- the cape: heavier cloth with a sewn trim that shines a little ---
box(0, 38, 12, 6, 8, { shut: true, base: 4, rag: 2, hem: 3, top: true });
[[0, 8], [8, 12], [20, 8], [28, 12]].forEach(([x, w], n) => {
  for (let i = 0; i < w; i++) if ((i + n) % 4 === 1) lights.put(x + i, 49, [50, 118, 127]);
});
dots([[12, 46], [13, 46], [14, 47], [15, 47]], cloth[6]);
hole(33, 47);
// The cord of the pendant and the die on it.
dots([[11, 46], [12, 47], [16, 46], [15, 47]], iron[3]);
box(40, 33, 3, 3, 1);
for (let j = 0; j <= 3; j++) for (let i = 0; i <= 7; i++) {
  if (j > 0 || i >= 1 && i <= 6) body.put(40 + i, 33 + j, bone[(i + j) % 3 ? 4 : 3]);
}
dots([[41, 34], [43, 36]], bone[2]);
body.put(42, 35, dark[2]);
lights.put(42, 35, shine);
for (let j = -1; j <= 1; j++) for (let i = -1; i <= 1; i++) if (i || j) lights.put(42 + i, 35 + j, [12, 38, 46]);

// --- the neck, dark cloth in the shadow of the hood ---
box(64, 96, 7, 4, 6, { shut: true, base: 1 });

// --- the robe: open in front, darker inside, a light behind the ribs ---
box(0, 52, 10, 11, 6, { shut: true, rag: 2, top: true });
for (let j = 0; j <= 10; j++) {
  const w = j < 3 ? 1 : j < 7 ? 2 : 3;
  for (let i = 5 - w; i <= 4 + w; i++) {
    if (body.get(6 + i, 58 + j)[3]) body.put(6 + i, 58 + j, cloth[i === 5 - w || i === 4 + w ? 5 : (i + j) % 3 ? 1 : 0]);
  }
}
dots([[9, 61], [12, 61], [9, 63], [12, 63]], bone[2]);
patch(24, 62, 4, 3);
hole(2, 63);
hole(19, 61);
stencil(['....aa....', '...abba...', '..abccba..', '..abccba..', '...abba...', '....aa....'],
  (x, y, c) => lights.put(6 + x, 59 + y, { a: [8, 26, 32], b: [20, 62, 74], c: [52, 140, 158] }[c]));

// --- the chain around the waist, and an end of it that hangs down ---
for (let i = 0; i <= 35; i++) for (const j of [0, 1]) {
  if (i % 4 < 3) body.put(40 + i, 45 + j, iron[i % 4 === 1 ? j ? 0 : 3 : j ? 1 : 2]);
}
for (let j = 0; j <= 6; j++) for (const i of [0, 1]) {
  if (j % 3 === 2 && i === 1) continue;
  body.put(76 + i, 38 + j, iron[[3, 1, 2][j % 3]]);
  body.put(79 - i, 38 + j, iron[[3, 1, 2][j % 3]]);
}

// --- the arm: pale and blocky; the sleeve: wide cloth that ends before the hand ---
for (let i = 0; i <= 15; i++) for (let j = 4; j <= 15; j++) {
  let s = j < 8 ? 1 : j < 12 ? 2 : 3;
  if (i % 4 === 0) s--;
  if (i % 4 === 2 && j % 3) s++;
  if (j === 12) s--;
  if (roll(14) === 0) s += roll(2) ? 1 : -1;
  body.put(64 + i, 20 + j, within(s, skin));
}
dots([[69, 35], [71, 35], [77, 35], [79, 35]], skin[1]);
for (let j = 0; j <= 3; j++) for (let i = 4; i <= 11; i++) body.put(64 + i, 20 + j, skin[i < 8 ? 1 : (i + j) % 4 ? 3 : 2]);
for (let n = 0; n <= 3; n++) side(80 + 4 * n, 24, 4, 9, { shift: 3 * n, rag: 1 });
side(84, 20, 4, 4, { base: 4 });
box(32, 52, 6, 4, 6, { shut: true, base: 4, rag: 2, hem: 4 });
side(56, 52, 5, 6, { rag: 3 });
side(61, 52, 5, 6, { rag: 3, shift: 2 });
for (let j = 0; j <= 5; j++) for (let i = 0; i <= 19; i++) {
  const window = j > 0 && j < 4 && (i > 5 && i < 9 || i > 10 && i < 14);
  if (j < 5 && (i < 5 || i >= 15 || window)) continue;
  body.put(66 + i, 52 + j, iron[j === 5 ? i % 5 === 2 ? 3 : 2 : 1]);
}

// --- the tail and the ribbons: every piece more worn than the one above ---
box(0, 69, 10, 4, 7, { rag: 2 });
box(34, 69, 10, 5, 6, { rag: 3 });
box(66, 69, 9, 5, 5, { rag: 3, base: 4 });
box(94, 69, 7, 5, 4, { rag: 3, base: 4 });
box(0, 80, 5, 5, 3, { rag: 3, base: 5 });
hole(44, 76);
hole(80, 75);
for (let i = 0; i <= 3; i++) for (const s of [0, 3]) {
  side(16 + 8 * i + s, 80, 3, 6, { shift: i * 3, base: i % 2 ? 4 : 3 });
  side(16 + 8 * i + s, 86, 3, 6, { shift: i * 3, rag: 3, base: i % 2 ? 4 : 3 });
}

// --- two pictures of mist ---
for (const n of [0, 1]) for (let k = 0; k <= 8; k++) {
  const a = 4 + roll(12), b = 4 + roll(15), l = 4 + roll(6);
  for (const r of [0, 1]) for (let i = 0; i < l; i++) {
    const x = a + i + r * (roll(3) - 1), far = Math.hypot(x - 11.5, b + r - 11.5);
    if (x >= 0 && x <= 23 && far <= 11) mist.put(24 * n + x, b + r, [150, 190, 204], far < 6 ? 120 : 70);
  }
}

body.save('entity/stranger');
lights.save('entity/stranger_lights');
mist.save('entity/stranger_mist');
