import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { locateGardenCandidate, nearbyGardenLocation, searchGardenLocations } from '../lib/gardenLocations.js'

const emptyLocation = { label: '', latitude: '', longitude: '' }

export default function GardenLocationFields({ garden }) {
  const { t } = useTranslation()
  const id = useId()
  const input = useRef(null)
  const locationRequest = useRef(null)
  const [location, setLocation] = useState(() => ({
    label: garden?.location ?? '',
    latitude: String(garden?.latitude ?? ''),
    longitude: String(garden?.longitude ?? ''),
  }))
  const [unselected, setUnselected] = useState(false)
  const [open, setOpen] = useState(false)
  const [activeIndex, setActiveIndex] = useState(-1)
  const [lookup, setLookup] = useState(null)
  const [pending, setPending] = useState(null)
  const [error, setError] = useState(null)

  const query = location.label.trim()
  const searchTerm = open && unselected && query.length >= 3 ? query : ''
  const currentLookup = searchTerm && lookup?.term === searchTerm ? lookup : null
  const suggestions = currentLookup?.suggestions ?? []
  const listId = id + '-suggestions'
  const optionId = (index) => listId + '-' + index
  const hasCoordinates = location.latitude !== '' && location.longitude !== ''

  useEffect(() => {
    if (!searchTerm) return
    const controller = new AbortController()
    const timer = window.setTimeout(async () => {
      try {
        const places = await searchGardenLocations(searchTerm, controller.signal)
        if (!controller.signal.aborted) setLookup({ term: searchTerm, suggestions: places })
      } catch {
        if (!controller.signal.aborted) setLookup({ term: searchTerm, error: true })
      }
    }, 350)
    return () => {
      window.clearTimeout(timer)
      controller.abort()
    }
  }, [searchTerm])

  useEffect(() => () => locationRequest.current?.abort(), [])

  function resetRequest() {
    locationRequest.current?.abort()
    locationRequest.current = null
    setPending(null)
    setError(null)
  }

  function startRequest(message) {
    resetRequest()
    setOpen(false)
    setPending(message)
    const controller = new AbortController()
    locationRequest.current = controller
    return controller.signal
  }

  function chooseLocation(place) {
    resetRequest()
    setLocation(place)
    setUnselected(false)
    setOpen(false)
    setActiveIndex(-1)
  }

  async function selectSuggestion(candidate) {
    const signal = startRequest('garden.resolvingLocation')
    try {
      const place = await locateGardenCandidate(candidate, signal)
      if (!signal.aborted) chooseLocation(place)
    } catch {
      if (!signal.aborted) {
        resetRequest()
        setError('garden.locationLookupError')
      }
    }
  }

  function useDeviceLocation() {
    if (!navigator.geolocation) {
      resetRequest()
      setError('garden.geolocationUnavailable')
      return
    }
    const signal = startRequest('garden.locating')
    navigator.geolocation.getCurrentPosition(async ({ coords }) => {
      if (signal.aborted) return
      const label = await nearbyGardenLocation(coords, signal).catch(() => '')
      if (!signal.aborted) chooseLocation({
        label,
        latitude: String(coords.latitude),
        longitude: String(coords.longitude),
      })
    }, ({ code }) => {
      if (signal.aborted) return
      resetRequest()
      setError(code === 1 ? 'garden.geolocationDenied' : 'garden.geolocationUnavailable')
    }, { timeout: 10000, maximumAge: 60000 })
  }

  function changeQuery(text) {
    resetRequest()
    setLocation({ ...emptyLocation, label: text })
    setUnselected(Boolean(text.trim()))
    setLookup(null)
    setOpen(true)
    setActiveIndex(-1)
  }

  function changeCoordinate(name, value) {
    resetRequest()
    setLocation((previous) => ({ ...previous, [name]: value }))
    setUnselected(false)
    setOpen(false)
  }

  function handleSearchKey(event) {
    if (event.nativeEvent.isComposing) return
    if (event.key === 'Escape' && open) {
      event.preventDefault()
      setOpen(false)
      setActiveIndex(-1)
    } else if (suggestions.length && (event.key === 'ArrowDown' || event.key === 'ArrowUp')) {
      event.preventDefault()
      const next = event.key === 'ArrowDown'
        ? (activeIndex + 1) % suggestions.length
        : (activeIndex <= 0 ? suggestions.length - 1 : activeIndex - 1)
      setActiveIndex(next)
      document.getElementById(optionId(next))?.scrollIntoView({ block: 'nearest' })
    } else if (event.key === 'Enter' && suggestions[activeIndex]) {
      event.preventDefault()
      selectSuggestion(suggestions[activeIndex])
    } else if (['ArrowDown', 'ArrowUp', 'Enter'].includes(event.key) && unselected && query.length >= 3 && !open) {
      event.preventDefault()
      setOpen(true)
    }
  }

  return <div className="garden-location">
    <label htmlFor={id}>{t('garden.location')}</label>
    <input id={id} name="location" ref={input} role="combobox" aria-autocomplete="list"
      aria-expanded={suggestions.length > 0} aria-controls={listId}
      aria-activedescendant={suggestions[activeIndex] ? optionId(activeIndex) : undefined}
      aria-describedby={id + '-hint'} autoComplete="off" maxLength={150} value={location.label}
      onChange={(event) => changeQuery(event.target.value)} onFocus={() => setOpen(!pending)}
      onClick={() => setOpen(!pending)}
      onBlur={() => { setOpen(false); setActiveIndex(-1) }} onKeyDown={handleSearchKey} />
    <p id={id + '-hint'} className="garden-location-hint">{t('garden.searchHint')}</p>
    <ul id={listId} className="garden-location-results" role="listbox" aria-label={t('garden.locationSuggestions')}
      hidden={!suggestions.length}>
      {suggestions.map((candidate, index) => <li role="presentation" key={candidate.type + ':' + candidate.id}>
        <button type="button" role="option" tabIndex={-1} id={optionId(index)} aria-selected={activeIndex === index}
          onMouseDown={(event) => event.preventDefault()} onClick={() => selectSuggestion(candidate)}>
          {candidate.label}
        </button>
      </li>)}
    </ul>
    <p role="status" className="garden-location-status">
      {pending ? t(pending) : searchTerm && !currentLookup ? t('garden.searchingLocations')
        : suggestions.length ? t('garden.locationResults', { count: suggestions.length })
        : currentLookup?.error ? t('garden.locationLookupError')
        : currentLookup ? t('garden.noLocations')
        : hasCoordinates && !query ? t('garden.deviceLocationSet') : null}
    </p>
    {error && <p role="alert" className="form-error">{t(error)}</p>}
    <div className="garden-location-actions">
        <button type="button" className="bank-button" disabled={Boolean(pending)} aria-describedby={id + '-gps-privacy'}
        onClick={useDeviceLocation}>{t('garden.useDeviceLocation')}</button>
      {(query || location.latitude !== '' || location.longitude !== '') &&
        <button type="button" className="bank-button" onClick={() => {
          chooseLocation(emptyLocation)
          input.current?.focus()
        }}>{t('garden.clearLocation')}</button>}
    </div>
    <p id={id + '-gps-privacy'} className="garden-location-hint">{t('garden.gpsPrivacy')}</p>
    <details>
      <summary>{t('garden.advancedLocation')}</summary>
      <p id={id + '-coordinates'}>{t('garden.coordinatesHint')}</p>
      <div className="garden-coordinates">
        <label>{t('garden.latitude')}
          <input name="latitude" type="number" step="any" min="-90" max="90" value={location.latitude}
            onChange={(event) => changeCoordinate('latitude', event.target.value)} aria-describedby={id + '-coordinates'}
            onInvalid={(event) => { event.currentTarget.closest('details').open = true }} />
        </label>
        <label>{t('garden.longitude')}
          <input name="longitude" type="number" step="any" min="-180" max="180" value={location.longitude}
            onChange={(event) => changeCoordinate('longitude', event.target.value)} aria-describedby={id + '-coordinates'}
            onInvalid={(event) => { event.currentTarget.closest('details').open = true }} />
        </label>
      </div>
    </details>
    <a className="garden-location-source" href="https://www.cartociudad.es/">{t('garden.locationSource')}</a>
    <input type="hidden" name="locationPending" value={String(Boolean(pending))} />
    <input type="hidden" name="locationUnselected" value={String(unselected)} />
  </div>
}
