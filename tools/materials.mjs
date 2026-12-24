// What the things of the mod are made of. Every texture takes its colours and its grain from here.

/** The table and the stool, their legs and frames, the playing field. */
export const OAK = [104, 67, 42], WALNUT = [106, 61, 38], FIELD = [150, 97, 58];
/** The cup is darker than the pouch. */
export const LEATHER = [126, 62, 35], CUP_LEATHER = [116, 56, 32], LINING = [82, 43, 28];
export const IRON = [72, 44, 30];
export const THREAD = [214, 154, 88], HOLE = [80, 38, 22];
/** From the edge that catches the light down to the one in the shade. */
export const BRASS = [[230, 174, 96], [206, 146, 73], [172, 113, 52], [126, 77, 36]];
export const ROPE = [[228, 178, 106], [204, 149, 82], [160, 106, 53], [184, 129, 68]];

/** A number from -1 to 1 for every pixel, always the same one. */
export function noise(x, y, seed = 0) {
  let n = Math.imul(x + 374, 668265263) ^ Math.imul(y + 61, 374761393) ^ Math.imul(seed + 7, 1274126177);
  n = Math.imul(n ^ n >>> 13, 1103515245);
  n = Math.imul(n ^ n >>> 15, 668265263);
  return ((n ^ n >>> 16) >>> 0) / 0x7fffffff - 1;
}

/** Lighter and warmer, or darker in the same hue. */
export const shade = (colour, by) => colour.map((c, i) => by < 0 ? c * (1 + by * [.8, .9, 1][i] / 105) : c + by * [1, .84, .62][i]);

/** Few tones, one clear step apart, as on the blocks of the game. */
const step = by => Math.round(by / 5) * 5;

/** @param u along the fibres, @param v across them */
export function wood(colour, u, v, by = 0, seed = 0) {
  const long = 5 + Math.round(3 * noise(v, 3, seed)), shift = Math.round(9 * noise(v, 5, seed));
  const fibre = 5 * noise(v, 1, seed) + 6 * noise(Math.floor((u + shift) / long), v, seed + 1) + 5 * noise(u, v, seed + 2);
  return shade(colour, by + step(fibre) - (noise(u, v, seed + 3) > .93 ? 10 : 0));
}

/** Pores in the shade, each with a lit edge. */
export function leather(colour, x, y, by = 0) {
  const pore = noise(x, y, 11) > .8, edge = noise(x - 1, y - 1, 11) > .8;
  return shade(colour, by + step(8 * noise(x, y, 12)) + (pore ? -13 : edge ? 9 : 0));
}

/** @param u along the edge, @param tone 0..3, see BRASS */
export function brass(u, v, tone) {
  return shade(BRASS[tone], step(5 * noise(u, v, 21) + 5 * noise(u >> 2, v, 22)) + (noise(u, v, 23) > .94 ? 12 : 0));
}

/** The head of a rivet, two pixels wide. */
export const rivet = (x, y, colour = IRON) => shade(colour, [26, 6, 0, -34][(y & 1) * 2 + (x & 1)]);

export const bone = (colour, x, y, by = 0) => shade(colour, by - 3 + 6 * noise(x, y, 31) + 3 * noise(x >> 2, y, 32));

export const rope = (i, x, y) => shade(ROPE[(i % 4 + 4) % 4], 5 * noise(x, y, 41));

/** Two pixels of thread and two of leather, the same from both ends of a seam that is this long. */
export const stitch = (x, y, length) => shade((Math.abs(x + .5 - length / 2) + .5) % 4 <= 1 ? THREAD : HOLE, 7 * noise(x, y, 51));
