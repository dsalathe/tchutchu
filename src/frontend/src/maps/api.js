async function getJson (url) {
  const res = await fetch(url)
  let body = null
  try { body = await res.json() } catch (e) { body = null }
  if (!res.ok) throw new Error((body && body.error) || `Request failed (${res.status})`)
  return body
}

export const fetchGallery = () => getJson('/api/maps/gallery')
export const fetchMap = id => getJson(`/api/maps/${encodeURIComponent(id)}`)
export const fetchPlaytest = id => getJson(`/api/maps/${encodeURIComponent(id)}/playtest`)
export const generateMap = ({ region, cities, seed }) =>
  getJson(`/api/maps/generate?region=${encodeURIComponent(region)}&cities=${cities}&seed=${seed}`)

export const randomSeed = () => Math.floor(Math.random() * 1000000)
