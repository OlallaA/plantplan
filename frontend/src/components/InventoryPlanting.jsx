import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import AppLink, { seedBankHref, seedbedHref } from './AppLink.jsx'
import LotDate from './LotDate.jsx'
import { SowingForm, TransplantForm } from './PlantingForms.jsx'

function cropLabel({ name, variety }) {
  return [name, variety].filter(Boolean).join(' — ')
}

export default function InventoryPlanting({ gardenView, inventory, onRetry, requestProps, onSaved, hideEmptyLink }) {
  const { t, i18n } = useTranslation()
  const [selectedId, setSelectedId] = useState('')
  const status = gardenView ? inventory.lotsStatus : inventory.stockStatus
  const options = gardenView ? inventory.lots : inventory.seeds.filter(({ quantity }) => quantity > 0)
  const optionId = (option) => String(gardenView ? option.id : option.cropSheetId)
  const selected = options.find((option) => optionId(option) === selectedId)
  const dateFormat = new Intl.DateTimeFormat(i18n.resolvedLanguage, { dateStyle: 'medium', timeZone: 'UTC' })

  function optionLabel(option) {
    const crop = cropLabel(option)
    if (!gardenView) return crop
    const recordedDate = option.sowingDate ?? option.registrationDate
    const date = recordedDate ? t(option.sowingDate ? 'flow.sownOn' : 'flow.registeredOn', {
      date: dateFormat.format(new Date(recordedDate)),
    }) : t('flow.undatedLot')
    const quantity = t('flow.pending', { count: option.quantity })
    return [crop, date, quantity, option.notes].filter(Boolean).join(' · ')
  }

  if (status === 'loading') return <p className="flow-empty" role="status">
    {t(gardenView ? 'flow.loadingLots' : 'seeds.loading')}
  </p>
  if (status === 'error') return <div className="empty-state">
    <p role="alert">{t(gardenView ? 'flow.loadLotsError' : 'seeds.loadError')}</p>
    <button type="button" className="bank-button" onClick={onRetry}>{t('actions.retry')}</button>
  </div>
  if (!options.length) return <div className="empty-state">
    <p>{t(gardenView ? 'flow.emptyLots' : 'flow.noSeedsToSow')}</p>
    {!hideEmptyLink && <AppLink className="bank-button" href={gardenView ? seedbedHref : seedBankHref}>
      {t(gardenView ? 'actions.seedbed' : 'actions.seedBank')}
    </AppLink>}
  </div>

  return <>
    <div className="bank-form">
      <label>{t(gardenView ? 'flow.seedlingLot' : 'flow.seedStock')}
        <select name={gardenView ? 'seedlingId' : 'cropSheetId'}
          value={selected ? selectedId : ''} disabled={requestProps.disabled}
          onChange={(event) => setSelectedId(event.target.value)}>
          <option value="" disabled>{t(gardenView ? 'flow.chooseSeedlingLot' : 'flow.chooseSeedStock')}</option>
          {options.map((option) => <option key={optionId(option)} value={optionId(option)}>
            {optionLabel(option)}
          </option>)}
        </select>
      </label>
    </div>
    <div role="status" aria-atomic="true">
      {selected && <div className="planting-selection">
        <strong>{cropLabel(selected)}</strong>
        <p>{t(gardenView ? 'flow.transplantStock' : 'flow.stock', { count: selected.quantity })}</p>
        {gardenView && <p><LotDate date={selected.sowingDate} registrationDate={selected.registrationDate} /></p>}
        {gardenView && selected.notes && <p>{selected.notes}</p>}
      </div>}
    </div>
    {selected && (gardenView ? <TransplantForm key={selectedId} {...requestProps} lot={selected}
      gardens={inventory.gardens} onSaved={(result) => onSaved(result, 'flow.transplanted')} />
      : <SowingForm key={selectedId} {...requestProps} sheetId={selected.cropSheetId}
        stock={selected.quantity} onSaved={(result) => onSaved(result, 'flow.sown')} />)}
  </>
}
