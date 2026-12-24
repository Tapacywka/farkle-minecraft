// Paints the dice, the cup and the pouch, and the same cup and die in the colours of the stranger.
// Run with node tools/dice.mjs from the project root.
import { paint, sheet, stencil } from './png.mjs';

const noise = (x, y) => Math.sin(x * 517 + y * 317 + 71) * 3156 % 1;
const shade = (colour, n) => colour.map((c, i) => c + n * [1, .9, .76][i]);

// --- the dice ---

const pips = [[4], [0, 8], [0, 4, 8], [0, 2, 6, 8], [0, 2, 4, 6, 8], [0, 2, 3, 5, 6, 8]];
const materials = {
  carved_die: [240, 219, 174], lucky_die: [255, 230, 152], weighted_die: [176, 146, 112],
  favourable_die: [213, 141, 96], even_die: [135, 177, 177], odd_die: [180, 196, 134], pie_die: [242, 179, 93]
};
// Keep ornament outside the pip grid, including on the six face.
const cuts = {
  lucky_die: { ink: [76, 43, 20], trim: [168, 101, 28], mark: 'star' },
  weighted_die: { ink: [38, 33, 30], trim: [72, 61, 51], mark: 'iron' },
  favourable_die: { ink: [82, 28, 21], trim: [121, 54, 30], mark: 'braid' },
  even_die: { ink: [22, 47, 63], trim: [47, 91, 99], mark: 'pairs' },
  odd_die: { ink: [42, 60, 30], trim: [69, 103, 49], mark: 'vines' },
  pie_die: { ink: [99, 46, 16], trim: [156, 79, 22], mark: 'crust' }
};

// Fold the rim into eight identical sectors. Only the outer three pixels carry trim.
function carving(mark, edge, n) {
  switch (mark) {
    case 'star': return edge === 1 && n >= 12 || edge === 2 && n >= 15;
    case 'iron': return edge === 1 || edge === 2 && n <= 3;
    case 'braid': return edge === 1 && (n <= 6 || n >= 10);
    case 'pairs': return edge === 1 && (n === 8 || n === 9 || n === 12 || n === 13);
    case 'vines': return edge === 1 && n <= 8 || edge === 2 && n <= 3;
    case 'crust': return edge === 1 && n % 4 < 2;
  }
}

// Pixel centres and grid centres are measured from the left and upper boundary.
// Even-sized marks stay centred on both the middle and the outer grid lines.
function diePixel(base, style, face, x, y, size) {
  const u = Math.min(x, size - 1 - x), v = Math.min(y, size - 1 - y);
  const edge = Math.min(u, v), n = Math.max(u, v);
  const icon = size === 16, step = icon ? 4 : 9, radius = icon ? 1 : 3;
  for (const i of pips[face]) {
    const dx = Math.abs(x + .5 - size / 2 - (i % 3 - 1) * step);
    const dy = Math.abs(y + .5 - size / 2 - (Math.floor(i / 3) - 1) * step);
    if (Math.max(dx, dy) >= radius || !icon && dx + dy >= 5) continue;
    const ink = face === 0 ? [171, 41, 23] : style?.ink ?? [57, 33, 23];
    return shade(ink, Math.max(dx, dy) > 1.5 ? -9 : 0);
  }
  if (icon && edge === 0) return [0, 0, 0, 0];
  if (style && carving(style.mark, icon ? edge * 2 - 1 : edge, icon ? n * 2 : n)) return style.trim;
  if (edge === 0) return shade(base, -39);
  const grain = noise(u >> (icon ? 0 : 1), v >> (icon ? 0 : 1));
  return shade(base, (grain > .42 ? -6 : 0) + (edge === 1 ? 6 : 0));
}

const face = (base, style) => (x, y) => diePixel(base, style, x >> 5, x % 32, y, 32);
for (const [name, base] of Object.entries(materials)) {
  const style = cuts[name];
  paint('entity/' + name, 192, 32, face(base, style));
  if (style) paint('item/' + name + '_icon', 16, 16, (x, y) => diePixel(base, style, 4, x, y, 16));
}

// --- the cup: folds of six pixels and panels of eight take turns; the lower half is the lining ---

function cup(x, y) {
  const u = x % 14, grain = noise(x >> 1, y >> 1) > .4 ? 7 : 0;
  if (y >= 16) return shade([70, 35, 23], grain - (y - 16) * 2);
  if (y === 0 || y === 15) return [218, 158, 78];
  if (y === 1 || y === 14) return u === 9 || u === 10 ? [101, 56, 28] : [163, 96, 39];
  if (y === 2 || y === 13) return [62, 30, 18];
  if (y === 3 || y === 12) return u % 2 ? [207, 145, 78] : [94, 42, 22];
  if (u === 0 || u === 5) return [81, 37, 21];
  if (u < 6) return shade([104, 47, 26], grain);
  const d = Math.abs(u - 9.5) + Math.abs(y - 7.5);
  return d === 3 ? [179, 96, 47] : d === 2 ? [75, 35, 20] : d === 1 ? [205, 126, 56] : shade([124, 59, 32], grain);
}
paint('entity/leather_beaker', 56, 32, cup);

// --- the pouch: the same leather, 56 pixels around and 24 up the side; the lower half is the inside ---

const pouch = sheet(64, 64);
for (const inside of [0, 32]) for (let y = 0; y < 28; y++) for (let x = 0; x < 56; x++) {
  let d = 0;
  if (((x >> 1) * 3 + (y >> 1) * 5) % 11 === 0) d -= 8;
  if (((x >> 1) * 5 + (y >> 1) * 7) % 13 === 0) d += 8;
  if (y > 17) d -= 6;
  if (y > 21) d -= 8;
  pouch.put(x, inside + y, (inside ? [84, 40, 24] : [128, 62, 34]).map(c => c + d));
}
for (let x = 0; x < 56; x++) {
  pouch.put(x, 0, [218, 158, 78]);
  pouch.put(x, 1, [163, 96, 39]);
  pouch.put(x, 2, [74, 34, 20]);
  pouch.put(x, 18, x % 2 ? [207, 145, 78] : [94, 42, 22]);
  pouch.put(x, 19, [94, 42, 22]);
  pouch.put(x, 20, [74, 34, 20]);
}
for (let x = 0; x < 56; x += 14) for (const seam of [x, x + 6]) for (let y = 3; y <= 23; y++) pouch.put(seam, y, [92, 42, 23]);
for (let x = 7; x < 56; x += 14) {
  stencil(['..##..', '.#ll#.', '#lool#', '#lool#', '.#ll#.', '..##..'], (i, j, c) =>
    pouch.put(x + i, 9 + j, { '#': [179, 96, 47], o: [207, 130, 56], l: [66, 31, 20] }[c]));
}
for (let x = 57; x < 64; x++) for (let y = 1; y <= 4; y++) pouch.put(x, y, (x + y) % 3 ? [224, 172, 96] : [168, 112, 52]);
pouch.save('entity/pouch_leather');

paint('item/dice_pouch', 16, 16, (x, y) => {
  const d = Math.abs(x - 7.5);
  if (y === 0 || y === 15 || d >= [0, 5, 4, 3, 4, 5, 6, 6, 7, 7, 7, 7, 6, 5, 4][y]) return [0, 0, 0, 0];
  if (y === 4 || x === 10 && y > 4 && y < 10) return [232, 180, 91];
  return shade([144, 87, 46], (x % 4 === 0 ? -21 : 0) - d * 4 - (y > 11 ? 25 : 0) + noise(x, y) * 8);
});

// --- the soft shadow under everything on the board ---

paint('entity/contact', 32, 32, (x, y) => {
  const r = Math.hypot(x - 15.5, y - 15.5) / 16;
  return [32, 13, 5, 164 * Math.max(0, 1 - r * r) ** 2];
});

// --- the stranger's own cup and dice: every shade becomes another one, and the one is a skull ---

const whole = pixel => pixel.map(c => Math.round(Math.max(0, Math.min(255, c))));
const lightness = ([r, g, b]) => .3 * r + .59 * g + .11 * b;

function ramp(value, steps) {
  let i = 1;
  while (i < steps.length - 1 && value > steps[i][0]) i++;
  const [from, ...a] = steps[i - 1], [to, ...b] = steps[i];
  const k = Math.max(0, Math.min(1, (value - from) / (to - from)));
  return a.map((c, n) => Math.floor(c + k * (b[n] - c) + .5));
}

// Leather becomes night-blue cloth and its brass trim becomes ice.
const night = [[10, 12, 22, 38], [35, 26, 46, 70], [55, 38, 68, 98], [75, 54, 94, 128], [105, 84, 136, 170], [150, 142, 196, 216],
  [180, 190, 232, 242]];
paint('entity/ghost_cup', 56, 32, (x, y) => ramp(lightness(whole(cup(x, y))), night));

const ice = [[20, 14, 30, 48], [40, 24, 46, 68], [150, 96, 140, 164], [188, 146, 192, 210], [215, 176, 214, 228], [232, 206, 236, 244]];
const skull = [
  '......##########......', '....##############....', '...################...', '..##################..', '..##################..',
  '.####################.', '.####################.', '.####################.', '.###....######....###.', '.##......####......##.',
  '.##......####......##.', '.##......####......##.', '.###....######....###.', '.########....########.', '..#######....#######..',
  '...######....######...', '....##############....', '.....############.....', '.....##.##..##.##.....', '.....##.##..##.##.....',
  '.....##.##..##.##.....', '......#.##..##.#......'];
const bone = face(materials.carved_die);
paint('entity/ghost_die', 192, 32, (x, y) => {
  const i = x - 5, j = y - 5;
  if (skull[j]?.[i] === '#') return j < 3 || i < 3 ? [52, 150, 184] : j > 15 || i > 18 ? [20, 96, 130] : [30, 122, 158];
  // Below the skull there is a face without its pip.
  const [r, g] = whole(bone(x, y));
  return ramp(lightness(whole(x < 32 && r > 120 && g < 60 ? bone(127 - x, y) : bone(x, y))), ice);
});
