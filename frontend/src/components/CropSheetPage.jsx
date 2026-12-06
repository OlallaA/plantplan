import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { apiRequest } from '../lib/api.js'
import { calendarMonths } from '../lib/calendarMonths.js'
import { cropDisplayName } from '../lib/cropDisplayName.js'
import AppLink, { homeHref, seedBankHref } from './AppLink.jsx'
import CultivationActions from './CultivationActions.jsx'
import CropDetailIllustration from './CropDetailIllustration.jsx'
import ActionNotice from './ActionNotice.jsx'

const periods = [
  ['sowing', 'sowingStartMonth', 'sowingEndMonth'],
  ['transplant', 'transplantStartMonth', 'transplantEndMonth'],
  ['harvest', 'harvestStartMonth', 'harvestEndMonth'],
]
const exposures = ['FULL_SUN', 'PARTIAL_SUN', 'PARTIAL_SHADE', 'SHADE']

function monthName(value) {
  return typeof value === 'number' ? calendarMonths[value - 1] : value
}

function editableValues(sheet) {
  const calendar = Object.fromEntries(periods.flatMap(([, start, end]) => [
    [start, monthName(sheet[start]) || null], [end, monthName(sheet[end]) || null],
  ]))
  return {
    name: sheet.name.trim(),
    variety: sheet.variety?.trim() || null,
    wateringFrequencyDays: Number(sheet.wateringFrequencyDays) || null,
    sunExposure: sheet.sunExposure || null,
    notes: sheet.notes?.trim() || null,
    ...calendar,
  }
}

export default function CropSheetPage({ sheet, status, token, onSignOut, onRetry, onSaved,
  stock, seeds, lots, crops, gardens, onCultivationChange, onDeleted }) {
  const { t } = useTranslation()
  const [working, setWorking] = useState(false)
  const requestProps = { token, onSignOut, disabled: working, onBusyChange: setWorking }
  return <div className="bank-page">
    <div className="sheet-nav">
      <AppLink className="bank-button" href={seedBankHref}>← {t('sheet.backToBank')}</AppLink>
      <AppLink className="bank-button" href={homeHref}>{t('actions.backToDashboard')}</AppLink>
    </div>
    <section className="cultivation-card bank-panel sheet-panel" aria-labelledby="sheet-heading">
      {(status !== 'ready' || !sheet) && <h1 id="sheet-heading">{t('sheet.heading')}</h1>}
      {status === 'loading' ? <p className="empty-state" role="status">{t('sheet.loading')}</p>
        : status === 'error' ? <div className="empty-state">
          <p role="alert">{t('sheet.loadError')}</p>
          <button type="button" className="bank-button" onClick={onRetry}>{t('actions.retry')}</button>
        </div> : sheet ? <>
          <header className="crop-feature">
            <CropDetailIllustration crop={sheet.catalogIconId} />
            <div className="crop-feature-copy">
              <h1 id="sheet-heading">{cropDisplayName(sheet.name, sheet.catalogIconId, t)}</h1>
              {sheet.variety && <p className="crop-feature-variety">{sheet.variety}</p>}
              {sheet.waterMin != null && <p className="catalog-water">
                {t('catalog.water')}{' · '}{t('catalog.amount', { min: sheet.waterMin, max: sheet.waterMax,
                  context: sheet.waterMin === sheet.waterMax ? 'single' : undefined })}
                {sheet.wateringGeneral && ` · ${t('catalog.generalEstimate')}`}
              </p>}
            </div>
          </header>
          <CultivationActions sheet={sheet} stock={stock} seeds={seeds} lots={lots} crops={crops} gardens={gardens}
            {...requestProps} onChanged={onCultivationChange} />
          <section className="sheet-edit-panel" aria-labelledby="sheet-edit-heading">
            <h2 id="sheet-edit-heading">{t('flow.editSheet')}</h2>
            <CropSheetForm sheet={sheet} {...requestProps} onSaved={onSaved} />
          </section>
          <DeleteCropSheet sheet={sheet} {...requestProps} onDeleted={onDeleted} />
        </>
          : <p className="empty-state" role="alert">{t('sheet.unavailable')}</p>}
    </section>
  </div>
}

function CropSheetForm({ sheet, token, onSignOut, onSaved, disabled, onBusyChange }) {
  const { t } = useTranslation()
  const [draft, setDraft] = useState(sheet)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)
  const [saved, setSaved] = useState(false)
  const values = editableValues(draft)
  const original = editableValues(sheet)
  const hasChanges = Object.keys(values).some((name) => values[name] !== original[name])

  function field(name, currentValue = draft[name]) {
    return {
      value: currentValue ?? '',
      onChange: (event) => {
        const value = event.target.value
        setDraft((current) => ({ ...current, [name]: value }))
        setError(null)
        setSaved(false)
      },
    }
  }

  async function submit(event) {
    event.preventDefault()
    if (disabled || busy || !hasChanges) return
    setSaved(false)
    if (!values.name) {
      setError('seeds.nameRequired')
      return
    }

    setBusy(true)
    onBusyChange(true)
    setError(null)
    try {
      const updated = await apiRequest(`/crop-sheets/${sheet.id}`, {
        token,
        method: 'PUT',
        body: values,
      })
      setDraft(updated)
      onSaved(updated)
      setSaved(true)
    } catch (failure) {
      if (failure.status === 401) onSignOut(true, token)
      else setError(failure.status === 409 ? 'sheet.duplicate' : 'sheet.saveError')
    } finally {
      setBusy(false)
      onBusyChange(false)
    }
  }

  return <form className="bank-form" onSubmit={submit} aria-busy={busy}>
    <fieldset disabled={disabled}>
      <div className="sheet-fields">
        <label>{t('seeds.cropName')}<input {...field('name')} maxLength={100} required /></label>
        <label>{t('seeds.varietyOptional')}<input {...field('variety')} maxLength={100} /></label>
        <label>{t('sheet.wateringDays')}<input {...field('wateringFrequencyDays')} type="number" min="1" max="2147483647" step="1" /></label>
        <label>{t('sheet.sunExposure')}
          <select {...field('sunExposure')}>
            <option value="">{t('sheet.unspecified')}</option>
            {exposures.map((value) => <option key={value} value={value}>{t(`sheet.exposures.${value}`)}</option>)}
          </select>
        </label>
      </div>
      <div className="sheet-periods">
        {periods.map(([period, start, end]) => <fieldset className="sheet-period" key={period}>
          <legend>{t(`sheet.${period}`)}</legend>
          {[start, end].map((name) => <label key={name}>{t(name === start ? 'sheet.start' : 'sheet.end')}
            <select {...field(name, monthName(draft[name]))}>
              <option value="">{t('sheet.unspecified')}</option>
              {calendarMonths.map((month) => <option key={month} value={month}>{t(`months.${month}`)}</option>)}
            </select>
          </label>)}
        </fieldset>)}
      </div>
      <label>{t('seeds.notesOptional')}<textarea {...field('notes')} rows="3" /></label>
      {error && <p className="form-error" role="alert">{t(error)}</p>}
      <ActionNotice>{saved && t('sheet.saved')}</ActionNotice>
      <button type="submit" disabled={busy || !hasChanges} className="bank-button bank-button-primary">
        {t(busy ? 'actions.saving' : 'sheet.save')}
      </button>
    </fieldset>
  </form>
}

function DeleteCropSheet({ sheet, token, onSignOut, disabled, onBusyChange, onDeleted }) {
  const { t } = useTranslation()
  const [confirming, setConfirming] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(false)
  const trigger = useRef(null)
  const cancelButton = useRef(null)

  async function remove(event) {
    event.preventDefault()
    if (disabled || busy) return
    setBusy(true)
    onBusyChange(true)
    setError(false)
    try {
      await apiRequest(`/crop-sheets/${sheet.id}`, { token, method: 'DELETE' })
      onDeleted(sheet.id)
    } catch (failure) {
      if (failure.status === 401) onSignOut(true, token)
      else if (failure.status === 404) onDeleted(sheet.id)
      else setError(true)
    } finally {
      setBusy(false)
      onBusyChange(false)
    }
  }

  function cancel() {
    setConfirming(false)
    setError(false)
    requestAnimationFrame(() => trigger.current?.focus())
  }

  return <div className="sheet-delete">
    {confirming ? <form onSubmit={remove} aria-busy={busy}>
      <p id="sheet-delete-description">{t('sheet.confirmDelete', {
        name: sheet.variety ? `${sheet.name} · ${sheet.variety}` : sheet.name,
      })}</p>
      {error && <p className="form-error" role="alert">{t('sheet.deleteError')}</p>}
      <div className="quantity-buttons">
        <button type="button" className="bank-button" disabled={disabled}
          ref={cancelButton} onClick={cancel}>{t('actions.cancel')}</button>
        <button type="submit" className="bank-button bank-button-danger" disabled={disabled}
          aria-describedby="sheet-delete-description">{t(busy ? 'sheet.deleting' : 'sheet.delete')}</button>
      </div>
    </form> : <button type="button" className="bank-button bank-button-danger" ref={trigger}
      disabled={disabled} onClick={() => {
        setConfirming(true)
        requestAnimationFrame(() => cancelButton.current?.focus())
      }}>{t('sheet.delete')}</button>}
  </div>
}
