import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import useCatalogRequest from '../lib/useCatalogRequest.js'
import { cropDisplayName } from '../lib/cropDisplayName.js'

function searchKey(value) {
  return value.trim().normalize('NFD').replace(/\p{M}/gu, '').toLowerCase()
}

function findSuggestions(query, sheets, catalog, language) {
  const key = searchKey(query)
  if (key.length < 2) return []

  const cropsById = new Map(catalog.map((crop) => [crop.id, crop]))
  const matches = (entry) => searchKey(entry).includes(key)
  const personal = sheets.filter((sheet) => {
    const crop = cropsById.get(sheet.catalogIconId)
    return matches(`${sheet.name} ${sheet.variety ?? ''}`) || Boolean(crop && (
      matches(`${crop.nameGl} ${sheet.variety ?? ''}`) || matches(`${crop.nameEs} ${sheet.variety ?? ''}`)
    ))
  }).map((sheet) => ({ id: sheet.id, name: sheet.name, variety: sheet.variety ?? '', catalogIconId: sheet.catalogIconId, source: 'personal' }))
  const fromCatalog = catalog.filter((crop) => matches(crop.nameGl) || matches(crop.nameEs))
    .map((crop) => ({ id: crop.id, name: language === 'es' ? crop.nameEs : crop.nameGl, source: 'catalog' }))
  return [...personal, ...fromCatalog]
}

export default function CropEntryFields({ sheets }) {
  const { t, i18n } = useTranslation()
  const catalog = useCatalogRequest('/catalog')
  const listId = useId()
  const inputRef = useRef(null)
  const [name, setName] = useState('')
  const [variety, setVariety] = useState('')
  const [selection, setSelection] = useState(null)
  const [open, setOpen] = useState(false)
  const [activeIndex, setActiveIndex] = useState(-1)
  const suggestions = open && !selection ? findSuggestions(name, sheets, catalog.items ?? [], i18n.resolvedLanguage) : []
  const optionId = (index) => `${listId}-${index}`

  useEffect(() => {
    const form = inputRef.current?.form
    function reset() {
      setName('')
      setVariety('')
      setSelection(null)
      setOpen(false)
      setActiveIndex(-1)
    }
    form?.addEventListener('reset', reset)
    return () => form?.removeEventListener('reset', reset)
  }, [])

  function select(entry) {
    setSelection(entry)
    setName(entry.name)
    if (entry.source === 'personal') setVariety(entry.variety)
    setOpen(false)
    setActiveIndex(-1)
  }

  function handleKey(event) {
    if (event.nativeEvent.isComposing) return
    if (event.key === 'Escape' && suggestions.length) {
      event.preventDefault()
      setOpen(false)
      setActiveIndex(-1)
    } else if (['ArrowDown', 'ArrowUp'].includes(event.key) && !selection) {
      if (!suggestions.length && open) return
      event.preventDefault()
      setOpen(true)
      if (!suggestions.length) return
      const next = event.key === 'ArrowDown' ? (activeIndex + 1) % suggestions.length
        : (activeIndex <= 0 ? suggestions.length - 1 : activeIndex - 1)
      setActiveIndex(next)
      document.getElementById(optionId(next))?.scrollIntoView({ block: 'nearest' })
    } else if (event.key === 'Enter' && suggestions[activeIndex]) {
      event.preventDefault()
      select(suggestions[activeIndex])
    }
  }

  return <>
    <div className="crop-entry-search">
      <label htmlFor={`${listId}-name`}>{t('seeds.cropName')}</label>
      <input id={`${listId}-name`} ref={inputRef} name="name" role="combobox" aria-autocomplete="list"
        aria-expanded={suggestions.length > 0} aria-controls={listId} autoComplete="off" maxLength={100} required
        aria-activedescendant={suggestions[activeIndex] ? optionId(activeIndex) : undefined}
        value={name} onKeyDown={handleKey} onFocus={() => setOpen(true)} onClick={() => setOpen(true)}
        onBlur={() => { setOpen(false); setActiveIndex(-1) }} onChange={(event) => {
          setName(event.target.value)
          if (selection?.source === 'personal') setVariety('')
          setSelection(null)
          setOpen(true)
          setActiveIndex(-1)
        }} />
      <ul className="crop-entry-results" id={listId} role="listbox" aria-label={t('flow.cropSuggestions')} hidden={!suggestions.length}>
        {suggestions.map((entry, index) => <li role="presentation" key={`${entry.source}-${entry.id}`}>
          <button type="button" role="option" tabIndex={-1} id={optionId(index)} aria-selected={activeIndex === index}
            onMouseDown={(event) => event.preventDefault()} onClick={() => select(entry)}>
            <strong>{cropDisplayName(entry.name, entry.catalogIconId, t)}{entry.variety && ` · ${entry.variety}`}</strong>
            <small>{t(entry.source === 'personal' ? 'flow.personalCrop' : 'flow.catalogCrop')}</small>
          </button>
        </li>)}
      </ul>
      {selection && <p className="crop-entry-selection" role="status">
        {t(selection.source === 'personal' ? 'flow.selectedCropSheet' : 'flow.selectedCatalogCrop')}
      </p>}
    </div>
    <label>{t('seeds.varietyOptional')}<input name="variety" maxLength={100} value={variety}
      onChange={(event) => {
        setVariety(event.target.value)
        if (selection?.source === 'personal') setSelection(null)
      }} />
    </label>
    <input type="hidden" name="cropSheetId" value={selection?.source === 'personal' ? selection.id : ''} />
    <input type="hidden" name="catalogId" value={selection?.source === 'catalog' ? selection.id : ''} />
    <input type="hidden" name="catalogLanguage" value={i18n.resolvedLanguage} />
  </>
}

export function readCropEntry(fields) {
  return {
    name: fields.get('name').trim(),
    variety: fields.get('variety').trim() || null,
    cropSheetId: Number(fields.get('cropSheetId')) || null,
    catalogId: fields.get('catalogId') || null,
    catalogLanguage: fields.get('catalogLanguage'),
  }
}
