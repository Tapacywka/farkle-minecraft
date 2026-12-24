// Builds the block and item models of the table and the board, and their block states. All lengths are model units: 16 to
// the block and one to a pixel. Run with node tools/models.mjs from the project root.
import { readFileSync, writeFileSync } from 'node:fs';
import { layout } from './layout.mjs';
import { assets } from './png.mjs';

const TABLE = 14;
const turnedFace = { north: 'east', east: 'south', south: 'west', west: 'north' };

/**
 * A box on the two by two blocks, cut where they meet.
 *
 * @param faces for each face that is seen: the name of its place in the texture and how far into it the face begins
 * @param turns how many times it is there, each time a quarter further around the middle
 */
function* box(sheet, from, to, faces, turns = 1) {
  for (let turn = 0; turn < turns; turn++) for (const [x, X] of [[from[0], Math.min(to[0], 16)], [Math.max(from[0], 16), to[0]]]) {
    for (const [z, Z] of [[from[2], Math.min(to[2], 16)], [Math.max(from[2], 16), to[2]]]) {
      if (x >= X || z >= Z) continue;
      let part = { from: [x, from[1], z], to: [X, to[1], Z], faces: {} };
      for (const [side, [name, u = 0, v = 0]] of Object.entries(faces)) {
        const cut = { west: x !== from[0], east: X !== to[0], north: z !== from[2], south: Z !== to[2] }[side];
        if (cut) continue;
        const flat = side === 'up' || side === 'down', [left, top] = layout[sheet].faces[name], [w, h] = layout[sheet].size;
        const a = u + { up: x - from[0], down: x - from[0], north: to[0] - X, south: x - from[0], west: z - from[2], east: to[2] - Z }[side];
        const b = v + (side === 'up' ? z - from[2] : side === 'down' ? to[2] - Z : 0);
        const wide = side === 'west' || side === 'east' ? Z - z : X - x, high = flat ? Z - z : to[1] - from[1];
        part.faces[side] = {
          texture: sheet === 'block/table' ? '#table' : '#board',
          uv: [(left + a) * 16 / w, (top + b) * 16 / h, (left + a + wide) * 16 / w, (top + b + high) * 16 / h]
        };
      }
      if (!Object.keys(part.faces).length) continue;
      for (let i = 0; i < turn; i++) part = quarter(part);
      yield part;
    }
  }
}

/** A quarter of a turn to the right, seen from above. */
function quarter({ from, to, faces }) {
  const turned = {};
  for (const [side, face] of Object.entries(faces)) {
    const by = side === 'up' ? 90 : side === 'down' ? 270 : 0;
    turned[turnedFace[side] ?? side] = by ? { ...face, rotation: ((face.rotation ?? 0) + by) % 360 } : face;
  }
  return { from: [32 - to[2], from[1], from[0]], to: [32 - from[2], to[1], to[0]], faces: turned };
}

const table = [
  ...box('block/table', [0, 12, 0], [32, TABLE, 32], { up: ['top'], down: ['underside'] }),
  // The edge is the same on all four sides.
  ...box('block/table', [0, 12, 0], [32, TABLE, 32], { north: ['edge'] }, 4),
  ...box('block/table', [5, 10, 3], [27, 12, 4], { north: ['beam outside'], south: ['beam inside'], down: ['beam below'] }, 4),
  ...box('block/table', [2, 0, 2], [5, 12, 5], {
    north: ['leg outside left'], west: ['leg outside right'], south: ['leg inside left'], east: ['leg inside right'], down: ['foot']
  }, 4)
];
const board = [
  ...box('block/board', [3, 1, 3], [29, 2, 29], { up: ['field'] }),
  ...box('block/board', [1, 0, 1], [31, 2, 31], { down: ['underside'] }),
  ...box('block/board', [1, 0, 1], [31, 2, 31], { north: ['side'] }, 4),
  // Each rail ends at the side of the next one.
  ...box('block/board', [1, 2, 1], [29, 3, 3], { north: ['rail outside'], up: ['rail top'], west: ['rail end'] }, 4),
  ...box('block/board', [3, 2, 1], [29, 3, 3], { south: ['rail inside'] }, 4)
];

const inBlock = (part, corner, up) => {
  const shift = ([x, y, z]) => [x - (corner & 1) * 16, y + up, z - (corner >> 1) * 16];
  return { ...part, from: shift(part.from), to: shift(part.to) };
};
const corner = (parts, i, up = 0) => parts.filter(p => p.from[0] >> 4 === (i & 1) && p.from[2] >> 4 === i >> 1).map(p => inBlock(p, i, up));
const item = (parts, up = 0) => parts.map(p => {
  const shift = ([x, y, z]) => [x - 8, y + up, z - 8];
  return { ...p, from: shift(p.from), to: shift(p.to) };
});

const textures = { particle: 'farkle:block/table', table: 'farkle:block/table', board: 'farkle:block/board' };
const ofBoard = { particle: 'farkle:block/board', board: 'farkle:block/board' };

function save(path, elements, textures, display) {
  const header = JSON.stringify({ parent: 'minecraft:block/block', textures, display }, null, 2).slice(0, -2);
  writeFileSync(assets + 'models/' + path + '.json', header + ',\n  "elements": [\n    ' + elements.map(e => JSON.stringify(e)).join(',\n    ') + '\n  ]\n}\n');
}

const lying = board.filter(p => !p.faces.down), multipart = [], variants = {};
for (let i = 0; i < 4; i++) {
  save('block/dice_table_' + i, corner(table, i), { particle: textures.particle, table: textures.table });
  save('block/dice_board_' + i, corner(lying, i, TABLE), ofBoard);
  save('block/dice_board_ground_' + i, corner(board, i), ofBoard);
  for (const name of ['dice_table_', 'dice_board_']) multipart.push({ when: { corner: String(i) }, apply: { model: 'farkle:block/' + name + i } });
  variants['corner=' + i] = { model: 'farkle:block/dice_board_ground_' + i };
}
writeFileSync(assets + 'blockstates/dice_table.json', JSON.stringify({ multipart }, null, 2) + '\n');
writeFileSync(assets + 'blockstates/dice_board.json', JSON.stringify({ variants }, null, 2) + '\n');
const { display } = JSON.parse(readFileSync(assets + 'models/item/dice_table.json'));
save('item/dice_table', [...item(table), ...item(lying, TABLE)], textures, display);
save('item/dice_board', item(board), ofBoard, display);
