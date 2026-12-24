// A sheet of pixels that becomes a PNG of the mod, and chance that is always the same.
import { writeFileSync } from 'node:fs';
import { crc32, deflateSync } from 'node:zlib';

export const assets = 'common/src/main/resources/assets/farkle/';

const u32 = n => {
  const b = Buffer.alloc(4);
  b.writeUInt32BE(n);
  return b;
};

function chunk(name, data) {
  const block = Buffer.concat([Buffer.from(name), data]);
  return Buffer.concat([u32(data.length), block, u32(crc32(block))]);
}

const byte = c => Math.round(Math.max(0, Math.min(255, c)));

/** Writes a texture. The pixel at (x, y) is [red, green, blue] and maybe alpha. */
export function paint(name, w, h, pixel, alpha = true) {
  const depth = alpha ? 4 : 3, stride = w * depth + 1, data = Buffer.alloc(stride * h);
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const [r, g, b, a = 255] = pixel(x, y);
    data.set([r, g, b, a].slice(0, depth).map(byte), stride * y + 1 + depth * x);
  }
  writeFileSync(assets + 'textures/' + name + '.png', Buffer.concat([
    Buffer.from('89504e470d0a1a0a', 'hex'),
    chunk('IHDR', Buffer.concat([u32(w), u32(h), Buffer.from([8, alpha ? 6 : 2, 0, 0, 0])])),
    chunk('IDAT', deflateSync(data)), chunk('IEND', Buffer.alloc(0))
  ]));
}

/** An empty sheet to draw on in any order. */
export function sheet(w, h) {
  const rows = Array.from({ length: h }, () => Array.from({ length: w }, () => [0, 0, 0, 0]));
  const inside = (x, y) => x >= 0 && y >= 0 && x < w && y < h;
  return {
    get: (x, y) => rows[y][x],
    put(x, y, [r, g, b], a = 255) {
      if (inside(x, y)) rows[y][x] = [r, g, b, a];
    },
    clear(x, y, w, h) {
      for (let j = y; j < y + h; j++) for (let i = x; i < x + w; i++) if (inside(i, j)) rows[j][i] = [0, 0, 0, 0];
    },
    save: name => paint(name, w, h, (x, y) => rows[y][x])
  };
}

/** Whole numbers below n that look random and are the same every time. */
export function chance(seed) {
  return n => {
    seed = Math.imul(seed, 1103515245) + 12345 & 0x7fffffff;
    return (seed >> 9) % n;
  };
}

/** Every row of a drawing made of letters: f(x, y, letter). Dots are left out. */
export function stencil(rows, f) {
  rows.forEach((row, y) => [...row].forEach((letter, x) => letter !== '.' && f(x, y, letter)));
}
