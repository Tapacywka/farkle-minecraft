// Where every face of the models of the mod lies in its texture. Places are [x, y, width, height] in pixels. The table, the
// board and the stool have 16 pixels to the block; each side of a die, the cup and the pouch has up to 16 of them.

const strip = (names, x, y, w, h) => Object.fromEntries(names.map((name, i) => [name, [x + i * w, y, w, h]]));
const around = (name, y, h) => Object.fromEntries(Array.from({ length: 8 }, (_, i) =>
  [name + ' ' + (i + 1), [(i >> 1) * 14 + (i & 1) * 6, y, i & 1 ? 8 : 6, h]]));

export const layout = {
  'block/table': {
    size: [64, 64],
    faces: {
      top: [0, 0, 32, 32], underside: [32, 0, 32, 32], edge: [0, 32, 32, 2],
      'beam outside': [0, 34, 22, 2], 'beam inside': [0, 36, 22, 2], 'beam below': [0, 38, 22, 1],
      ...strip(['leg outside left', 'leg outside right', 'leg inside left', 'leg inside right'], 32, 32, 3, 12), foot: [44, 32, 3, 3]
    }
  },
  'block/board': {
    size: [64, 64],
    faces: {
      field: [0, 0, 26, 26], underside: [32, 0, 30, 30],
      'rail outside': [2, 32, 28, 1], 'rail end': [0, 32, 2, 1], side: [0, 33, 30, 2], 'rail top': [0, 36, 28, 2], 'rail inside': [0, 39, 26, 1]
    }
  },
  'entity/stool': {
    size: [32, 32],
    faces: {
      seat: [0, 0, 8, 8], 'seat below': [8, 0, 8, 8],
      'seat front': [0, 8, 8, 2], 'seat right': [8, 8, 8, 2], 'seat back': [0, 10, 8, 2], 'seat left': [8, 10, 8, 2],
      ...strip(['leg outside', 'leg front or back', 'leg inside', 'leg towards the middle'], 0, 12, 2, 7), foot: [8, 12, 2, 2],
      'rail top': [16, 0, 8, 1], 'rail below': [16, 1, 8, 1], 'rail front': [16, 2, 8, 1], 'rail back': [16, 3, 8, 1],
      'rail left end': [24, 0, 1, 1], 'rail right end': [24, 1, 1, 1]
    }
  },
  'entity/cup': {
    size: [64, 64],
    faces: { ...around('outside', 0, 16), ...around('inside', 16, 16), rim: [0, 32, 56, 1], underside: [0, 34, 12, 12], bottom: [12, 34, 12, 12] }
  },
  'entity/pouch': {
    size: [64, 64],
    faces: {
      ...Object.assign({}, ...[['hem', 0, 4], ['neck', 4, 4], ['shoulder', 8, 6], ['belly', 14, 6], ['foot', 20, 4]].flatMap(([name, y, h]) =>
        [around(name, y, h), around(name + ' inside', y + 32, h)])),
      edge: [0, 24, 56, 1], underside: [0, 56, 8, 8], bottom: [8, 56, 8, 8], cord: [56, 0, 6, 3], bead: [56, 3, 6, 3]
    }
  }
};
for (const kind of ['ordinary', 'lucky', 'weighted', 'favourable', 'even', 'odd', 'pie']) {
  layout['entity/' + kind + '_die'] = { size: [96, 16], faces: strip(['1', '2', '3', '4', '5', '6'], 0, 0, 16, 16) };
}
