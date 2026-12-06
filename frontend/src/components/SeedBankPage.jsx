import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { apiRequest } from '../lib/api.js'
import AppLink, { homeHref, seedBankEntryId } from './AppLink.jsx'
import RelatedCropSheets from './RelatedCropSheets.jsx'
import ActionNotice from './ActionNotice.jsx'
import { SeedInventoryMessage, SeedPacket } from './SeedBankCard.jsx'
import CropEntryFields, { readCropEntry } from './CropEntryFields.jsx'

export default function SeedBankPage({ inventory, archiveStatus, activeSheets, archivedSheets, deletedSheet,
  onRetry, token, onSignOut, onStockSaved }) {
  const { t } = useTranslation()
  const { seeds, status } = inventory

  return <div className="bank-page">
    <AppLink className="bank-button" href={homeHref}>← {t('actions.backToDashboard')}</AppLink>
    <div className="bank-grid">
      <section className="cultivation-card bank-panel" aria-labelledby="bank-heading">
        <div className="card-heading">
          <h1 id="bank-heading">{t('seeds.heading')}</h1>
          {status === 'ready' && <span className="count-badge">{t('seeds.records', { count: seeds.length })}</span>}
        </div>
        <ActionNotice>{deletedSheet && t('sheet.deleted')}</ActionNotice>
        {seeds.length ? <ul className="wood-cabinet full-seed-list">
          {seeds.map((seed) => <li key={seed.id}>
            <SeedPacket seed={seed} />
            {seed.notes && <p className="seed-notes">{seed.notes}</p>}
          </li>)}
        </ul> : <SeedInventoryMessage status={status} onRetry={onRetry} />}
        <RelatedCropSheets activeHeading="sheet.activeWithoutStock" activeSheets={activeSheets}
          archivedSheets={archivedSheets} status={archiveStatus} onRetry={onRetry} />
      </section>
      {status === 'ready' && <section className="cultivation-card bank-panel" id={seedBankEntryId} tabIndex={-1} aria-labelledby="add-seed-heading">
        <h2 id="add-seed-heading">{t('actions.addSeeds')}</h2>
        <SeedForm sheets={inventory.sheets} token={token} onSignOut={onSignOut} onStockSaved={onStockSaved} />
      </section>}
    </div>
  </div>
}

function SeedForm({ sheets, token, onSignOut, onStockSaved }) {
  const { t } = useTranslation()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)
  const [saved, setSaved] = useState(false)

  async function submit(event) {
    event.preventDefault()
    const form = event.currentTarget
    const fields = new FormData(form)
    const crop = readCropEntry(fields)
    setSaved(false)
    if (!crop.name) {
      setError('seeds.nameRequired')
      return
    }

    setBusy(true)
    setError(null)
    try {
      const result = await apiRequest('/seeds/stock', {
        token,
        body: {
          ...crop,
          quantity: Number(fields.get('quantity')),
          notes: fields.get('notes').trim() || null,
        },
      })
      onStockSaved(result)
      form.reset()
      setSaved(true)
    } catch (failure) {
      if (failure.status === 401) onSignOut(true, token)
      else setError(failure.status === 409 ? 'flow.cultivationVarietyRequired' : 'seeds.saveError')
    } finally {
      setBusy(false)
    }
  }

  return <form className="bank-form" onSubmit={submit} aria-busy={busy}>
    <fieldset disabled={busy}>
      <CropEntryFields sheets={sheets} />
      <label>{t('seeds.quantityLabel')}<input name="quantity" type="number" min="1" max="2147483647" step="1" required /></label>
      <label>{t('seeds.notesOptional')}<textarea name="notes" rows="2" /></label>
      {error && <p className="form-error" role="alert">{t(error)}</p>}
      <ActionNotice>{saved && t('seeds.saved')}</ActionNotice>
      <button type="submit" className="bank-button bank-button-primary">{t(busy ? 'actions.saving' : 'seeds.save')}</button>
    </fieldset>
  </form>
}
