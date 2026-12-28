// Boxes that show pieces of one texture: what the cup, the pouches and the stool are built of. All sizes are in pixels of the finer
// pack, two to a unit of a model.
import assert from 'node:assert/strict';
import { model, sheet } from './assets.mjs';

export const turned = (rotation, scale, translation) => ({ rotation, translation, scale: [scale, scale, scale] });

/** How a pouch is held, worn and shown. */
export const HELD = {
  gui_light: 'side', display: {
    gui: turned([30, 225, 0], .54), ground: turned([0, 0, 0], .3, [0, 1, 0]), fixed: turned([0, 180, 0], .56),
    firstperson_righthand: turned([0, -32, 0], .32, [0, 3, 0]), firstperson_lefthand: turned([0, -32, 0], .32, [0, 3, 0]),
    thirdperson_righthand: turned([75, -24, 0], .3, [0, 1.5, 1]), thirdperson_lefthand: turned([75, -24, 0], .3, [0, 1.5, 1]),
    head: turned([0, 0, 0], .55, [0, 12, 0])
  }
};

const SHEET = 64;

/**
 * The rim of a cup from above, in four strips: where each is on the sheet, where it is in the picture and its size. They lie
 * apart from the bottom of the cup, because one of the large pixels would reach from the rim down to it.
 */
const RIM = [[0, 56, 0, 0, 24, 2], [24, 56, 0, 22, 24, 2], [48, 0, 0, 0, 2, 24], [52, 0, 22, 0, 2, 24]];

/** The face that shows this piece of the texture. */
export function piece(u, v, w, h) {
  assert(u >= 0 && v >= 0 && u + w <= SHEET && v + h <= SHEET, [u, v, w, h] + ' leaves the texture');
  return { uv: [u, v, u + w, v + h].map(p => p * 16 / SHEET), texture: '#all' };
}

/**
 * Something that shows a picture of itself from every side: a box of it shows the piece where it is.
 *
 * @param at       its lower corner in the model
 * @param pictures where the pictures begin in the texture: side, lining, top and under, or whatever else its faces name
 */
export class Thing {
  elements = [];
  /** Whether the pack with large pixels has it, too. */
  large = true;

  constructor(name, at, [wide, high, deep], pictures) {
    Object.assign(this, { name, at, wide, high, deep, pictures, sheet: sheet(SHEET, SHEET) });
  }

  /** @param faces the picture for each side of the box, @param stand how far its outermost sides stand out from there */
  box(from, to, faces, stand = [0, 0, 0, 0, 0, 0]) {
    const [x0, y0, z0] = from.map((v, i) => v - stand[i]), [x1, y1, z1] = to.map((v, i) => v + stand[i + 3]), { wide, high, deep } = this;
    const pieces = {
      north: [wide - x1, high - y1, x1 - x0, y1 - y0], south: [x0, high - y1, x1 - x0, y1 - y0],
      west: [z0, high - y1, z1 - z0, y1 - y0], east: [deep - z1, high - y1, z1 - z0, y1 - y0],
      up: [x0, z0, x1 - x0, z1 - z0], down: [x0, deep - z1, x1 - x0, z1 - z0]
    };
    const element = { from: [x0, y0, z0].map((v, i) => v / 2 + this.at[i]), to: [x1, y1, z1].map((v, i) => v / 2 + this.at[i]), faces: {} };
    // What stands out beyond a picture shows the nearest piece of it.
    const inside = (v, size, all) => Math.max(0, Math.min(v, all - size));
    for (const [side, picture] of Object.entries(faces)) {
      const [u, v, w, h] = pieces[side], flat = side === 'up' || side === 'down', across = side === 'west' || side === 'east' ? deep : wide;
      if (picture === 'rim') {
        const [s, t, x, y] = RIM.find(([, , x, y, a, b]) => u >= x && v >= y && u + w <= x + a && v + h <= y + b);
        element.faces[side] = piece(s + u - x, t + v - y, w, h);
        continue;
      }
      const [s, t] = this.pictures[picture];
      element.faces[side] = piece(s + inside(u, w, across), t + inside(v, h, flat ? deep : high), w, h);
    }
    this.elements.push(element);
  }

  /**
   * A layer that goes in by n on every side and by another cut at its corners. No side of it goes on behind another: the
   * game draws a face a hair smaller than it is, and what is hidden would show at the corner.
   */
  layer(low, high, n, { cut = 0, ...flat } = {}) {
    const a = n, b = this.wide - n, p = n + cut, q = b - cut, side = 'side';
    if (!cut) {
      this.box([a, low, a], [b, high, b], { north: side, south: side, west: side, east: side, ...flat });
      return;
    }
    this.box([p, low, p], [q, high, q], flat);
    this.box([p, low, a], [q, high, p], { north: side, west: side, east: side, ...flat });
    this.box([p, low, q], [q, high, b], { south: side, west: side, east: side, ...flat });
    this.box([a, low, p], [p, high, q], { west: side, north: side, south: side, ...flat });
    this.box([q, low, p], [b, high, q], { east: side, north: side, south: side, ...flat });
  }

  /** Walls around a hollow, two pixels thick. With a cut they go around the corners in steps. */
  walls(low, high, n, { cut = 0, stand = 0, ...flat } = {}) {
    const a = n, b = this.wide - n, c = a + 2, d = b - 2, p = a + cut, q = b - cut, side = 'side', lining = 'lining';
    const inner = cut ? [p, q] : [c, d];
    this.box([inner[0], low, a], [inner[1], high, c], { north: side, south: lining, ...(cut && { west: side, east: side }), ...flat }, [0, 0, stand, 0, 0, 0]);
    this.box([inner[0], low, d], [inner[1], high, b], { south: side, north: lining, ...(cut && { west: side, east: side }), ...flat }, [0, 0, 0, 0, 0, stand]);
    const ends = cut ? 0 : stand;
    this.box([a, low, p], [c, high, q], { west: side, east: lining, north: side, south: side, ...flat }, [stand, 0, ends, 0, 0, ends]);
    this.box([d, low, p], [b, high, q], { east: side, west: lining, north: side, south: side, ...flat }, [0, 0, ends, stand, 0, ends]);
    if (cut > 2) for (const x of [c, q]) for (const z of [c, q]) {
      this.box([x, low, z], [x + cut - 2, high, z + cut - 2], {
        west: x === c ? side : lining, east: x === c ? lining : side, north: z === c ? side : lining, south: z === c ? lining : side, ...flat
      });
    }
  }

  /** A flat bottom for such walls, so that nothing shows between them and what is below. */
  floor(y, n, cut, faces) {
    const a = n + 2, b = this.wide - a, p = n + Math.max(cut, 2), q = this.wide - p;
    this.box([a, y, p], [b, y, q], faces);
    if (p === a) return;
    this.box([p, y, a], [q, y, p], faces);
    this.box([p, y, q], [q, y, b], faces);
  }

  /** @param corners whether something shows them twice: the walls to the west and the east have them */
  rim(colour, corners = false) {
    for (const [u, v, x0, y0, w, h] of RIM) for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
      if (corners || w < h || x > 1 && x < w - 2) this.sheet.put(u + x, v + y, () => colour(x0 + x, y0 + y));
    }
  }

  /** Fills a picture, or a part of it. */
  paint(picture, w, h, colour) {
    const [u, v] = this.pictures[picture];
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) this.sheet.put(u + x, v + y, () => colour(x, y));
  }

  /** @param shape the model with the boxes, if other things have the same ones */
  save(display = {}, name = 'item/' + this.name, shape) {
    const all = 'farkle:item/' + this.name, textures = { particle: all, all }, elements = this.elements;
    if (shape) model(shape, { ...display, elements });
    model(name, shape ? { parent: 'farkle:' + shape, textures } : { ...display, textures, elements });
    this.elements = [];
    this.sheet.save('item/' + this.name, this.large);
  }
}

/** A pouch with a cord and a hem. */
export class Bag extends Thing {
  /** A piece of the cord: the same strip of texture on all of its sides. */
  strand(from, to, picture = 'cord') {
    const [w, h, d] = to.map((v, i) => v - from[i]), rope = this.pictures[picture];
    const element = { from: from.map((v, i) => v / 2 + this.at[i]), to: to.map((v, i) => v / 2 + this.at[i]), faces: {} };
    for (const [side, [a, b]] of Object.entries({ north: [w, h], south: [w, h], west: [d, h], east: [d, h], up: [w, d], down: [w, d] })) {
      element.faces[side] = piece(...rope, a, b);
    }
    this.elements.push(element);
  }

  /** The top of the four walls of the hem: four pixels of metal, lit along the outer edge from both sides. */
  brim(walls) {
    for (const e of walls) {
      const w = (e.to[0] - e.from[0]) * 2, d = (e.to[2] - e.from[2]) * 2, flat = w > d, far = (e.from[flat ? 2 : 0] + e.to[flat ? 2 : 0]) / 2 > 8;
      const [u, v] = this.pictures[flat ? 'brim' : 'hem'], in4 = far ? 4 - Math.min(w, d) : 0;
      e.faces.up = flat ? piece(u, v + in4, w, d) : piece(u + in4, v, w, d);
    }
  }
}
