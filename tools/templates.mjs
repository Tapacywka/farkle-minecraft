// Paints every texture of the models anew as a template: each face has a flat colour of its own. This overwrites whatever
// has been painted before. Run with node tools/templates.mjs from the project root.
import assert from 'node:assert/strict';
import { layout } from './layout.mjs';
import { paint } from './png.mjs';

/** Hue 0..360, the others 0..1. */
export function colour(hue, saturation, light) {
  const part = n => {
    const k = (n + hue / 30) % 12;
    return Math.round(255 * (light - saturation * Math.min(light, 1 - light) * Math.max(-1, Math.min(k - 3, 9 - k, 1))));
  };
  return [part(0), part(8), part(4)];
}

const hues = { ordinary: 40, lucky: 48, weighted: 220, favourable: 8, even: 200, odd: 100, pie: 28 };
// Three dots in a row, as they lie on a die.
const pips = [[4], [0, 8], [0, 4, 8], [0, 2, 6, 8], [0, 2, 4, 6, 8], [0, 2, 3, 5, 6, 8]];

/** The colour of each face. No two in one texture are the same. */
export function colours(name) {
  const { faces } = layout[name], kind = name.match(/entity\/(\w+)_die/)?.[1], found = {}, rings = [];
  Object.keys(faces).forEach((face, i) => {
    const [, part, side] = face.match(/^(.*?) ?(\d*)$/);
    if (kind) {
      found[face] = colour(hues[kind] + (i % 2 ? 9 : -9), kind === 'ordinary' ? .3 : kind === 'weighted' ? .12 : .55, .8 - .07 * i);
    } else if (side) {
      // Once around the colours for the sides of each ring, and every ring darker than the one before it.
      if (!rings.includes(part)) rings.push(part);
      found[face] = colour(side * 45, .7, .74 - .05 * rings.indexOf(part));
    } else {
      found[face] = colour(i * 137.5 % 360, .6, i % 2 ? .52 : .66);
    }
  });
  const all = Object.values(found).map(String);
  assert.equal(new Set(all).size, all.length, name + ' has a colour twice');
  return found;
}

for (const [name, { size: [w, h], faces }] of Object.entries(layout)) {
  const tone = colours(name), die = name.endsWith('_die');
  const pixel = (x, y) => {
    const at = Object.entries(faces).find(([, [l, t, wide, high]]) => x >= l && y >= t && x < l + wide && y < t + high);
    if (!at) return [0, 0, 0, 0];
    // The dots stay, or nobody could read the dice.
    const dot = (Math.floor((x % 16 - 2) / 5)) + 3 * Math.floor((y - 2) / 5);
    const inside = x % 16 > 1 && x % 16 < 14 && y > 1 && y < 14 && (x % 16 - 2) % 5 < 2 && (y - 2) % 5 < 2;
    if (die && inside && pips[Number(at[0]) - 1].includes(dot)) return at[0] === '1' ? [150, 30, 24] : [34, 28, 24];
    return tone[at[0]];
  };
  paint(name, w, h, pixel);
  // What flies about when a die or the pouch is used up.
  if (die && name !== 'entity/ordinary_die') paint('item/' + name.slice(7) + '_icon', 16, 16, () => tone[1]);
}
paint('item/dice_pouch', 16, 16, () => colours('entity/pouch')['belly 1']);

// The soft shadow under everything on the board.
paint('entity/contact', 16, 16, (x, y) => {
  const r = Math.hypot(x - 7.5, y - 7.5) / 8;
  return [32, 13, 5, 164 * Math.max(0, 1 - r * r) ** 2];
});
