const geocoderBase = 'https://www.cartociudad.es/geocoder/api/geocoder/'

async function geocode(endpoint, params, signal) {
  const url = new URL(endpoint, geocoderBase)
  url.search = new URLSearchParams(params)
  const response = await fetch(url, { signal: AbortSignal.any([signal, AbortSignal.timeout(6000)]) })
  if (!response.ok) throw new Error('CartoCiudad request failed')
  return response.json()
}

function labelFor({ address, muni, province, postalCode }) {
  const parts = address?.trim().split(/\s*,\s*/) ?? []
  for (const detail of [muni, province, postalCode]) {
    if (detail && !parts.some((part) => part.toLowerCase().includes(detail.toLowerCase()))) parts.push(detail)
  }
  return [...new Set(parts)].join(', ').slice(0, 150)
}

export async function searchGardenLocations(query, signal) {
  const candidates = await geocode('candidates', { q: query, limit: 6 }, signal)
  return candidates.filter(({ id, type, address }) => id && type && address)
    .map((candidate) => ({ ...candidate, label: labelFor(candidate) }))
}

export async function locateGardenCandidate(candidate, signal) {
  const hasCoordinates = ({ lat, lng }) => Number.isFinite(lat) && Math.abs(lat) <= 90
    && Number.isFinite(lng) && Math.abs(lng) <= 180 && (lat !== 0 || lng !== 0)
  const match = hasCoordinates(candidate) ? candidate
    : await geocode('find', { id: candidate.id, type: candidate.type }, signal)
  if (!hasCoordinates(match)) throw new Error('CartoCiudad did not return coordinates')
  return { label: candidate.label, latitude: String(match.lat), longitude: String(match.lng) }
}

export async function nearbyGardenLocation({ latitude, longitude }, signal) {
  const match = await geocode('reverseGeocode', { lat: latitude.toFixed(2), lon: longitude.toFixed(2) }, signal)
  return labelFor({ address: match.poblacion || match.muni, muni: match.muni, province: match.province })
}
