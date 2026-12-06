// Adapts a generated map (from /api/maps) to the shape the game UI uses for the classic board (chMap.json).
// Route and ticket order must match the server, which refers to them by index.
export function toDataMap (map) {
  const station = id => ({ id, name: map.stations[id].name })
  return {
    generated: map,
    stations: map.stations.map(s => ({ id: s.id, name: s.name })),
    routes: map.routes.map(r => ({
      id: r.id,
      from: r.from,
      to: r.to,
      length: r.length,
      level: r.tunnel ? 'UNDERGROUND' : 'OVERGROUND',
      color: r.color
    })),
    tickets: map.tickets.map((t, i) => ({ id: i, from: [station(t.from)], to: [station(t.to)], points: [t.points] }))
  }
}

/** Map spec sent with INIT_GAME: base64 of "cities|seed|region". */
export function encodeMapSpec ({ region, cities, seed }) {
  return btoa(unescape(encodeURIComponent(`${cities}|${seed}|${region}`)))
}
