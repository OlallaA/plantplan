import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { apiRequest } from '../lib/api.js'

const fieldLabels = {
  name: 'seeds.cropName',
  variety: 'seeds.varietyOptional',
  quantity: 'flow.plantQuantity',
  gardenId: 'flow.destination',
  location: 'garden.location',
  latitude: 'garden.latitude',
  longitude: 'garden.longitude',
}

export default function CultivationForm({ token, onSignOut, path, action, conflict, payload, onSaved, children,
  disabled = false, onBusyChange, method, validate, onCancel, validationLabels = {} }) {
  const { t, i18n } = useTranslation()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)

  async function submit(event) {
    event.preventDefault()
    if (busy || disabled) return
    const form = event.currentTarget
    const fields = new FormData(form)
    const body = payload(fields)
    const validationError = validate?.(body, fields)
    if (validationError) {
      setError({ key: validationError })
      return
    }
    setBusy(true)
    onBusyChange?.(true)
    setError(null)
    try {
      const result = await apiRequest(path, { token, body, method })
      form.reset()
      onSaved(result)
    } catch (failure) {
      if (failure.status === 401) onSignOut(true, token)
      else {
        const fields = failure.fields?.filter((name) => form.elements.namedItem(name)
          && (Object.hasOwn(validationLabels, name) || Object.hasOwn(fieldLabels, name)))
        if (fields?.length) {
          setError({ key: 'flow.invalidFields', fields })
          requestAnimationFrame(() => form.elements.namedItem(fields[0])?.focus())
        } else {
          setError({ key: failure.status === 409 && conflict ? conflict : 'flow.saveError' })
        }
      }
    } finally {
      setBusy(false)
      onBusyChange?.(false)
    }
  }

  return <form className="bank-form" onSubmit={submit} aria-busy={busy}>
    <fieldset disabled={busy || disabled}>
      {children}
        {error && <p className="form-error" role="alert">{t(error.key, error.fields && {
          fields: new Intl.ListFormat(i18n.resolvedLanguage).format(
            error.fields.map((name) => t(validationLabels[name] ?? fieldLabels[name])),
          ),
        })}</p>}
      <button type="submit" className="bank-button bank-button-primary">{t(busy ? 'actions.saving' : action)}</button>
      {onCancel && <button type="button" className="bank-button" onClick={onCancel}>{t('actions.cancel')}</button>}
    </fieldset>
  </form>
}

export function QuantityField({ label = 'flow.plantQuantity', max = 2147483647 }) {
  const { t } = useTranslation()
  return <label>{t(label)}<input name="quantity" type="number" min="1" max={max} step="1" required /></label>
}

export function GardenField({ gardens }) {
  const { t } = useTranslation()
  return <label>{t('flow.destination')}
    <select name="gardenId" defaultValue={gardens.length === 1 ? gardens[0].id : ''} required>
      <option value="" disabled>{t('flow.chooseGarden')}</option>
      {gardens.map((garden) => <option key={garden.id} value={garden.id}>{garden.name}</option>)}
    </select>
  </label>
}
