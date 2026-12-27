// Writes the assets of the mod: JSON in one format and textures as PNG.
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname } from 'node:path';
import { crc32, deflateSync } from 'node:zlib';
import { halved, noise, quartered, shade } from './materials.mjs';

const assets = 'common/src/main/resources/assets/farkle/';
/** The built-in packs that players can turn on: all textures with pixels half as large, and the dice, cups and pouches with large ones. */
const pack = name => 'common/src/main/resources/resourcepacks/' + name + '/assets/farkle/';

/** Whatever fits into a line of this length stays in it, all else and longer lists of names have a line for each value. */
const LINE = 100;

export function format(value, indent = '') {
  if (value === null || typeof value !== 'object') return JSON.stringify(value);
  const list = Array.isArray(value), [open, close] = list ? '[]' : '{}';
  const parts = nested => list ? value.map(v => format(v, nested))
    : Object.entries(value).filter(([, v]) => v !== undefined).map(([key, v]) => JSON.stringify(key) + ': ' + format(v, nested));
  const line = parts('').join(', ');
  if (!line) return open + close;
  const names = list && value.length > 3 && typeof value[0] === 'string';
  if (!names && !line.includes('\n') && indent.length + line.length <= LINE) return list ? '[' + line + ']' : '{ ' + line + ' }';
  const deeper = indent + '  ';
  return open + '\n' + deeper + parts(deeper).join(',\n' + deeper) + '\n' + indent + close;
}

/** The top level always has a line for each of its values. */
export function json(name, value) {
  const rows = Object.entries(value).filter(([, v]) => v !== undefined).map(([key, v]) => '  ' + JSON.stringify(key) + ': ' + format(v, '  '));
  writeFileSync(assets + name + '.json', '{\n' + rows.join(',\n') + '\n}\n');
}

export const model = (name, { parent, gui_light, textures, display, elements }) =>
  json('models/' + name, { parent, gui_light, textures, display, elements });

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

/** Four pixels of one colour look like a large one: the last of them gets another tone. */
function apart(rows) {
  for (let y = 1; y < rows.length; y++) for (let x = 1; x < rows[0].length; x++) {
    const at = rows[y][x], four = [at, rows[y][x - 1], rows[y - 1][x], rows[y - 1][x - 1]];
    if (four.some(p => p?.[3] !== 255 || p.some((c, i) => Math.abs(c - at[i]) > 4))) continue;
    const colour = at.slice(0, 3), dark = Math.max(...colour) < 40;
    rows[y][x] = [...shade(colour, dark || noise(x, y, 99) > 0 && Math.max(...colour) < 235 ? 7 : -9).map(byte), 255];
  }
  return rows;
}

function png(file, rows) {
  const w = rows[0].length, h = rows.length;
  const data = Buffer.alloc((w * 4 + 1) * h);
  rows.forEach((row, y) => row.forEach((p, x) => p && data.set(p, (w * 4 + 1) * y + 1 + 4 * x)));
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, Buffer.concat([
    Buffer.from('89504e470d0a1a0a', 'hex'), chunk('IHDR', Buffer.concat([u32(w), u32(h), Buffer.from([8, 6, 0, 0, 0])])),
    chunk('IDAT', deflateSync(data)), chunk('IEND', Buffer.alloc(0))
  ]));
}

/** A sheet to draw on in any order. Colours are [red, green, blue]; what nothing is drawn on stays transparent. */
export function sheet(w, h) {
  const grid = (w, h, fill) => Array.from({ length: h }, () => Array.from({ length: w }, fill));
  const rows = grid(w, h, () => null), coarse = grid(w / 2, h / 2, () => []), coarsest = grid(w / 4, h / 4, () => []);
  return {
    /** @param draw gives the colour of this pixel */
    put(x, y, draw, alpha = 255) {
      rows[y][x] = [...draw(), alpha].map(byte);
      coarse[y >> 1][x >> 1].push([...halved(draw), alpha]);
      coarsest[y >> 2][x >> 2].push([...quartered(draw), alpha]);
    },
    /** @param large whether the pack with large pixels has it, too */
    save(name, large = false) {
      const mean = all => all.length ? all[0].map((_, i) => byte(all.reduce((sum, p) => sum + p[i], 0) / all.length)) : null;
      png(assets + 'textures/' + name + '.png', apart(coarse.map(row => row.map(mean))));
      png(pack('32x') + 'textures/' + name + '.png', apart(rows));
      if (large) png(pack('8x') + 'textures/' + name + '.png', apart(coarsest.map(row => row.map(mean))));
    }
  };
}

/**
 * A square texture of the pack with large pixels that has an odd number of them, so that there is one in the middle. In the
 * file each takes 16: the game halves its textures for the distance four times, and all of them only as often as the one
 * that allows it least.
 */
export function odd(name, size, draw) {
  const all = Array.from({ length: size * 16 }, (_, i) => i >> 4);
  png(pack('8x') + 'textures/' + name + '.png', all.map(y => all.map(x => [...draw(x, y).map(byte), 255])));
}
