// Pure geometry for drawing a generated map as SVG: car slots along routes and label placement.

export const CAR_COLORS = {
  BLACK: '#3d3d40',
  VIOLET: '#9b6bc4',
  BLUE: '#3d8fd6',
  GREEN: '#4f9d4a',
  YELLOW: '#f2cf3d',
  ORANGE: '#ee8a2e',
  RED: '#d6433b',
  WHITE: '#f8f6f0',
  NEUTRAL: '#bdb6aa'
}

const TRACK_OFFSET = 6.5
const CAR_HEIGHT = 9
const CAR_GAP = 2.5

export function pathD (path) {
  if (!path.points.length) return ''
  const [first, ...rest] = path.points
  return 'M' + first[0] + ' ' + first[1] + rest.map(p => 'L' + p[0] + ' ' + p[1]).join('') + (path.closed ? 'Z' : '')
}

function stationRadius (station, bigPopulation) {
  return station.population >= bigPopulation ? 7.5 : 5.5
}

export function bigPopulation (map) {
  const pops = map.stations.map(s => s.population).sort((a, b) => b - a)
  return pops[Math.min(pops.length - 1, Math.floor(pops.length * 0.2))] || 0
}

/** Car rectangles for one route: [{x, y, w, h, angle}] centred on each slot. */
export function routeCars (map, route, bigPop) {
  const a = map.stations[route.from]
  const b = map.stations[route.to]
  const dx = b.x - a.x
  const dy = b.y - a.y
  const dist = Math.hypot(dx, dy)
  const ux = dx / dist
  const uy = dy / dist
  // perpendicular offset for the two tracks of a double route
  const lane = route.lane === 1 ? -1 : route.lane === 2 ? 1 : 0
  const ox = -uy * TRACK_OFFSET * lane
  const oy = ux * TRACK_OFFSET * lane
  const start = stationRadius(a, bigPop) + 3
  const end = dist - stationRadius(b, bigPop) - 3
  const usable = Math.max(end - start, route.length * 4)
  const slot = usable / route.length
  const w = Math.max(slot - CAR_GAP, 2)
  const angle = Math.atan2(dy, dx) * 180 / Math.PI
  const cars = []
  for (let i = 0; i < route.length; i++) {
    const t = start + slot * (i + 0.5)
    cars.push({ x: a.x + ux * t + ox, y: a.y + uy * t + oy, w, h: CAR_HEIGHT, angle })
  }
  return cars
}

function overlaps (r, boxes) {
  return boxes.some(o => r.x < o.x + o.w && r.x + r.w > o.x && r.y < o.y + o.h && r.y + r.h > o.y)
}

/** Places each station label at the first of 8 positions that does not overlap other labels, stations or cars. */
export function placeLabels (map, carsByRoute, fontSize = 12) {
  const bigPop = bigPopulation(map)
  const obstacles = map.stations.map(s => {
    const r = stationRadius(s, bigPop)
    return { x: s.x - r, y: s.y - r, w: 2 * r, h: 2 * r }
  })
  for (const cars of carsByRoute) {
    for (const c of cars) {
      const rad = c.angle * Math.PI / 180
      for (const t of [-0.4, 0, 0.4]) {
        const px = c.x + Math.cos(rad) * c.w * t
        const py = c.y + Math.sin(rad) * c.w * t
        obstacles.push({ x: px - 4, y: py - 4, w: 8, h: 8 })
      }
    }
  }
  const placed = []
  const order = [...map.stations].sort((a, b) => b.population - a.population)
  const labels = {}
  for (const s of order) {
    const r = stationRadius(s, bigPop)
    const big = s.population >= bigPop
    const size = big ? fontSize + 1 : fontSize
    const w = s.name.length * size * 0.56
    const h = size
    const d = r + 3
    const candidates = [
      { x: s.x + d, y: s.y - h / 2, anchor: 'start' },
      { x: s.x - d - w, y: s.y - h / 2, anchor: 'end' },
      { x: s.x - w / 2, y: s.y - d - h, anchor: 'middle' },
      { x: s.x - w / 2, y: s.y + d, anchor: 'middle' },
      { x: s.x + d * 0.7, y: s.y - d * 0.7 - h, anchor: 'start' },
      { x: s.x - d * 0.7 - w, y: s.y - d * 0.7 - h, anchor: 'end' },
      { x: s.x + d * 0.7, y: s.y + d * 0.7, anchor: 'start' },
      { x: s.x - d * 0.7 - w, y: s.y + d * 0.7, anchor: 'end' }
    ]
    let best = candidates[0]
    let bestScore = Infinity
    for (const [i, c] of candidates.entries()) {
      const box = { x: c.x, y: c.y, w, h }
      const out = c.x < 2 || c.y < 2 || c.x + w > map.width - 2 || c.y + h > map.height - 2
      const score = (overlaps(box, placed) ? 100 : 0) + (overlaps(box, obstacles) ? 10 : 0) + (out ? 50 : 0) + i * 0.1
      if (score < bestScore) {
        bestScore = score
        best = c
      }
    }
    placed.push({ x: best.x, y: best.y, w, h })
    const tx = best.anchor === 'start' ? best.x : best.anchor === 'end' ? best.x + w : best.x + w / 2
    labels[s.id] = { x: tx, y: best.y + h * 0.82, anchor: best.anchor, size, big }
  }
  return labels
}
