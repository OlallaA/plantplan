import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import AppLink, { gardenEntryId, homeHref, seedbedEntryId } from './AppLink.jsx'
import ActionNotice from './ActionNotice.jsx'
import CultivationForm, { GardenField, QuantityField } from './CultivationForm.jsx'
import GardenForm from './GardenForm.jsx'
import GardenCard from './GardenCard.jsx'
import InventoryPlanting from './InventoryPlanting.jsx'
import SeedbedCard from './SeedbedCard.jsx'
import CropEntryFields, { readCropEntry } from './CropEntryFields.jsx'

export default function CultivationOverview({ page, inventory, onRetry, token, onSignOut, onChanged, relatedSheets }) {
  const { t } = useTranslation()
  const [notice, setNotice] = useState(null)
  const [deletedGarden, setDeletedGarden] = useState(null)
  const [fromInventory, setFromInventory] = useState(false)
  const [saving, setSaving] = useState(false)
  const { status, gardens, lots } = inventory
  const gardenView = page === 'gardens'
  const formId = gardenView ? gardenEntryId : seedbedEntryId
  const action = gardenView ? 'actions.addPlant' : 'flow.addSeedlings'
  const requestProps = { token, onSignOut, disabled: saving, onBusyChange: setSaving }

  useEffect(() => {
    if (status === 'ready' && window.location.hash === `#${formId}`) {
      document.getElementById(formId)?.focus()
    }
  }, [formId, status])

  function saved(result, message) {
    onChanged(result)
    setNotice(message)
  }

  function selectSource(useInventory) {
    setNotice(null)
    setFromInventory(useInventory)
  }

  return <div className="bank-page">
    <AppLink className="bank-button" href={homeHref}>← {t('actions.backToDashboard')}</AppLink>
    <div className="bank-grid">
      {gardenView ? <GardenCard gardens={gardens} status={status} onRetry={onRetry} full
        token={token} onSignOut={onSignOut} onGardenSaved={(garden) => onChanged({ garden })}
        deleteNotice={deletedGarden && t('garden.deleted', { name: deletedGarden })}
        onGardenDeleted={(id, name) => {
          onChanged({ deletedGardenId: id })
          setDeletedGarden(name)
          requestAnimationFrame(() => document.getElementById('garden-heading')?.focus())
        }} />
        : <SeedbedCard lots={lots} status={status} onRetry={onRetry} full relatedSheets={relatedSheets} />}
      {status === 'ready' && <section className="cultivation-card bank-panel" id={formId} tabIndex={-1} aria-labelledby="plant-entry-heading">
        <h2 id="plant-entry-heading">{t(action)}</h2>
        <ActionNotice>{notice && t(notice)}</ActionNotice>
        {gardenView && !gardens.length ? <>
          <p className="flow-empty">{t('flow.gardenRequired')}</p>
          <GardenForm {...requestProps}
            onSaved={(garden) => saved({ garden }, 'flow.gardenCreated')} />
        </> : <>
          <div className="planting-sources" role="group" aria-label={t('flow.plantingSource')}>
            <button type="button" className="bank-button"
              aria-pressed={!fromInventory} disabled={saving} onClick={() => selectSource(false)}>
              <span className="planting-source-check" aria-hidden="true">✓</span>
              {t(gardenView ? 'flow.newGardenPlant' : 'flow.newSeedling')}
            </button>
            <button type="button" className="bank-button"
              aria-pressed={fromInventory} disabled={saving} onClick={() => selectSource(true)}>
              <span className="planting-source-check" aria-hidden="true">✓</span>
              {t(gardenView ? 'flow.transplantFromSeedbed' : 'flow.sowFromSeedBank')}
            </button>
          </div>
          {fromInventory ? <InventoryPlanting gardenView={gardenView} inventory={inventory} onRetry={onRetry}
            requestProps={requestProps} onSaved={saved} /> : <CultivationForm {...requestProps} action={action}
            conflict="flow.cultivationVarietyRequired"
            path={gardenView ? '/crops/entry' : '/seedlings/entry'}
            payload={(fields) => ({
              ...readCropEntry(fields),
              quantity: Number(fields.get('quantity')),
              ...(gardenView ? { gardenId: Number(fields.get('gardenId')) } : {}),
            })}
            onSaved={(result) => saved(result, gardenView ? 'flow.gardenAdded' : 'flow.seedlingsAdded')}>
            <CropEntryFields sheets={inventory.sheets} />
            <QuantityField />
            {gardenView && <GardenField gardens={gardens} />}
          </CultivationForm>}
        </>}
        {gardenView && gardens.length > 0 && <details className="flow-card flow-create-garden">
          <summary>{t('actions.addGarden')}</summary>
          <GardenForm {...requestProps}
            onSaved={(garden) => saved({ garden }, 'flow.gardenCreated')} />
        </details>}
      </section>}
    </div>
  </div>
}
