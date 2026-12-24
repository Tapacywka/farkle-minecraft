// Builds the table and the board: their textures, models and block states. One texel = 1/32 block.
// Run with node tools/table.mjs from the project root.
import assert from 'node:assert/strict';
import { json, model, sheet } from './assets.mjs';
import { brass, FIELD, noise, OAK, rivet, shade, WALNUT, wood } from './materials.mjs';

const SIDE = 64;

function texture(name, pixel) {
  const s = sheet(SIDE, SIDE);
  for (let y = 0; y < SIDE; y++) for (let x = 0; x < SIDE; x++) s.put(x, y, pixel(x, y));
  s.save('block/' + name);
}

/** Which of the boards this pixel is on, and the shade its edges give it. The gaps lie the same way from both ends. */
function board(p, gaps) {
  const n = gaps.filter(gap => gap <= p).length, at = n ? p - gaps[n - 1] : p + 1;
  return { n, at, edge: at === 0 ? -34 : at === 1 ? 8 : gaps[n] === p + 1 ? -9 : 0 };
}

/** A dark eye in a board and the fibres that go around it. */
function knot(u, v) {
  const far = Math.hypot(u / 1.7, v);
  return far < .9 ? -30 : far < 1.4 ? -14 : far < 2.1 ? 6 : 0;
}

texture('tavern_oak', (x, y) => {
  const a = Math.min(x, SIDE - 1 - x), b = Math.min(y, SIDE - 1 - y), d = Math.min(a, b), far = Math.max(a, b);
  if (d < 4) {
    // Brass corner straps with their pins, and the rails between them.
    if (far < 8) return a === 2 && b === 2 || far === 6 && d === 2 ? shade([72, 44, 30], 9 * noise(x, y)) : brass(x, y, d);
    return a < b ? wood(WALNUT, y, x, [24, 2, -10, -38][d]) : wood(WALNUT, x, y, [24, 2, -10, -38][d]);
  }
  const { n, at, edge } = board(y - 4, [7, 15, 23, 32, 40, 48]);
  const eye = knot(x - [15, 44, 21, 52, 10, 37, 29][n], at - (n % 2 ? 3 : 4));
  return wood(FIELD, x, y, [-7, 5, -2, 7, -4, 4, -6][n] + edge + eye + (d === 4 ? -24 : d === 5 ? -8 : 0), n);
});

// Mouldings in the upper quarter, then the underside, and upright wood below.
texture('tavern_frame', (x, y) => {
  if (y < 8) return wood(WALNUT, x, y, [22, -2, -27, 18, 0, -7, -16, -34][y]);
  if (y < 16) return brass(x, y, y % 4);
  if (y < 32) return wood(WALNUT, x, y, y === 16 ? -26 : -3);
  return wood(WALNUT, y, x, [10, 2, -3, -14, 0, 6, 2, -10][x % 8]);
});

texture('inn_table', (x, y) => {
  const a = Math.min(x, SIDE - 1 - x), b = Math.min(y, SIDE - 1 - y), d = Math.min(a, b);
  if (a >= 2 && a <= 3 && b >= 2 && b <= 3) return rivet(x, y);
  const { n, edge } = board(x, [8, 17, 26, 37, 46, 55]);
  return wood(OAK, y, x, [6, -4, 8, -2, 6, -5, 3][n] + edge + (d === 0 ? 19 : d === 1 ? 5 : 0), n);
});

// The table and the removable board have separate origins, surfaces and texture sets.
// All lengths below are in Minecraft model units (16 per block).
const tableTextures = {
  particle: 'farkle:block/inn_table', wood: 'farkle:block/inn_table', frame: 'farkle:block/tavern_frame'
};
const boardTextures = {
  particle: 'farkle:block/tavern_oak', field: 'farkle:block/tavern_oak', frame: 'farkle:block/tavern_frame'
};
const tableHeight = 14, boardHeight = 2, inset = 2, rail = 1.5;
assert.equal(tableHeight + boardHeight, 16);

const turned = (rotation, scale, translation) => ({ rotation, translation, scale: [scale, scale, scale] });
const display = {
  gui: turned([30, 225, 0], .32), ground: turned([0, 0, 0], .12, [0, 3, 0]), fixed: turned([0, 0, 0], .25),
  thirdperson_righthand: turned([75, 45, 0], .18, [0, 2.5, 0]),
  firstperson_righthand: turned([0, 45, 0], .2), firstperson_lefthand: turned([0, 225, 0], .2)
};
const save = (name, elements, textures, display) =>
  model(name, { parent: 'minecraft:block/block', textures, display, elements });

function translate(elements, dx, dy, dz) {
  const shift = ([x, y, z]) => [x + dx, y + dy, z + dz];
  return elements.map(e => ({ ...e, from: shift(e.from), to: shift(e.to) }));
}

// Builds one quarter, mirrored for the other three. Only external faces are emitted.
function quarter(i) {
  const east = i & 1, south = i >> 1, ox = east * 16, oz = south * 16;
  const table = [], board = [];

  function part(dest, x, y, z, X, Y, Z, band, top, skip = '') {
    if (east) [x, X] = [16 - X, 16 - x];
    if (south) [z, Z] = [16 - Z, 16 - z];
    const faces = {};
    const uv = (a, b, c, d, texture = '#frame') => ({ uv: [a / 2, b / 2, c / 2, d / 2], texture });
    const side = (a, b) => uv(a, band, b, band + Y - y);
    if (z !== 0 || !south) faces.north = side(32 - ox - X, 32 - ox - x);
    if (Z !== 16 || south) faces.south = side(ox + x, ox + X);
    if (x !== 0 || !east) faces.west = side(oz + z, oz + Z);
    if (X !== 16 || east) faces.east = side(32 - oz - Z, 32 - oz - z);
    if (top === '#field') {
      // The four-pixel corner straps fill precisely the width of the raised rails.
      const map = p => y < boardHeight ? 16 + (p - 16) * 14 / (16 - inset - rail)
        : p <= inset + rail ? (p - inset) * 2 / rail
        : p >= 32 - inset - rail ? 32 - (32 - inset - p) * 2 / rail : 16 + (p - 16) * 14 / (16 - inset - rail);
      faces.up = uv(map(ox + x), map(oz + z), map(ox + X), map(oz + Z), top);
    } else if (top === '#wood') faces.up = uv(ox + x, oz + z, ox + X, oz + Z, top);
    else if (top) faces.up = uv(x, 16 + z, X, 16 + Z);
    faces.down = uv(x, 32 - Z, X, 32 - z);
    for (const dir of skip.split(' ')) {
      const actual = dir === 'west' && east ? 'east' : dir === 'north' && south ? 'south' : dir;
      delete faces[actual];
    }
    dest.push({ from: [x, y, z], to: [X, Y, Z], faces });
  }

  // The table with a flat top.
  part(table, 0, 12, 0, 16, tableHeight, 16, 0, '#wood');
  part(table, .5, 11, .5, 16, 12, 16, 2.5);
  part(table, 5, 9, 2, 16, 11, 3, 8, false, 'west');
  part(table, 2, 9, 5, 3, 11, 16, 8, false, 'north');
  part(table, 1, 9, 1, 5, 11, 5, 16, false, 'down');
  part(table, 1, 8, 1, 5, 9, 5, 4);
  part(table, 1.5, 3, 1.5, 4.5, 8, 4.5, 17, false, 'down');
  part(table, 1, 2, 1, 5, 3, 5, 4, true, 'down');
  part(table, 1, 0, 1, 5, 2, 5, 1.5);

  // The board, with its underside at y = 0: a narrow dark foot, the tray and the rails.
  const a = inset, b = a + rail, h = boardHeight;
  part(board, a + .5, 0, a + .5, 16, .5, 16, 3.5);
  part(board, a, .5, a, 16, h, 16, 1.5, '#field');
  part(board, a, h, a, b, h + 1, b, 4, '#field', 'down');
  delete board.at(-1).faces[east ? 'west' : 'east'];
  delete board.at(-1).faces[south ? 'north' : 'south'];
  part(board, b, h, a, 16, h + 1, b, 0, '#field', 'west down');
  part(board, a, h, b, b, h + 1, 16, 0, '#field', 'north down');
  return { table, board, ox, oz };
}

// Without the faces where the board meets the table.
function mountedOnTable(board) {
  return translate(board, 0, tableHeight, 0).map(e => {
    const faces = { ...e.faces };
    if (e.from[1] === tableHeight) delete faces.down;
    return { ...e, faces };
  });
}

const multipart = [], variants = {}, tableAll = [], boardAll = [];
for (let i = 0; i < 4; i++) {
  const { table, board, ox, oz } = quarter(i);
  const offset = parts => translate(parts, ox - 8, 0, oz - 8);
  tableAll.push(...offset(table));
  boardAll.push(...offset(board));
  for (const [name, parts, textures] of [['dice_table', table, tableTextures], ['dice_board', mountedOnTable(board), boardTextures]]) {
    save('block/' + name + '_' + i, parts, textures);
    multipart.push({ when: { corner: String(i) }, apply: { model: 'farkle:block/' + name + '_' + i } });
  }
  save('block/dice_board_ground_' + i, board, boardTextures);
  variants['corner=' + i] = { model: 'farkle:block/dice_board_ground_' + i };
}
json('blockstates/dice_table', { multipart });
json('blockstates/dice_board', { variants });

assert.equal(Math.max(...tableAll.map(e => e.to[1])), tableHeight);
assert.equal(Math.min(...boardAll.map(e => e.from[1])), 0);
const all = [...tableAll, ...mountedOnTable(boardAll)];
for (const [i, a] of all.entries()) {
  for (const b of all.slice(i + 1)) {
    assert(a.to.some((v, j) => v <= b.from[j] || b.to[j] <= a.from[j]), 'intersecting table parts');
  }
  for (const f of Object.values(a.faces)) assert(f.uv.every(v => v >= 0 && v <= 16));
}
save('item/dice_table', all, { ...tableTextures, field: boardTextures.field }, display);
save('item/dice_board', boardAll, boardTextures, display);
