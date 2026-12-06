import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import CultivationForm, { GardenField, QuantityField } from './CultivationForm.jsx'
import GardenForm from './GardenForm.jsx'
import InventoryPlanting from './InventoryPlanting.jsx'
import LotDate from './LotDate.jsx'
import { SowingForm, TransplantForm } from './PlantingForms.jsx'
import QuantityEditor from './QuantityEditor.jsx'
import ActionNotice from './ActionNotice.jsx'
import { groupDatedRecords, seedlingLotDate, totalPlants } from '../lib/presentation.js'

export default function CultivationActions({ sheet, stock, seeds, lots, crops, gardens, token, onSignOut,
  onChanged, disabled, onBusyChange }) {
  const { t, i18n } = useTranslation()
  const [notice, setNotice] = useState(null)
  const requestProps = { token, onSignOut, disabled, onBusyChange }
  const dateFormat = new Intl.DateTimeFormat(i18n.resolvedLanguage, { dateStyle: 'medium', timeZone: 'UTC' })
  const seedlingGroups = groupDatedRecords(lots, (lot) => lot.cropSheetId, seedlingLotDate)
  const gardenGroups = groupDatedRecords(crops, (crop) => crop.gardenId, (crop) => crop.transplantDate)

  function entry(fields) {
    return { cropSheetId: sheet.id, name: sheet.name, quantity: Number(fields.get('quantity')) }
  }

  function saved(result, section, message) {
    onChanged(result)
    setNotice({ section, message })
  }

  function emptied(section, headingId) {
    setNotice({ section, message: 'flow.quantitySaved' })
    requestAnimationFrame(() => document.getElementById(headingId)?.focus())
  }

  return <div className="cultivation-flow">
    <section className="sheet-stock" aria-labelledby="sheet-seed-stock">
      <h2 id="sheet-seed-stock">{t('seeds.heading')}</h2>
      <div className="flow-card">
        <QuantityEditor {...requestProps} path={`/crop-sheets/${sheet.id}/seeds`}
          quantity={stock} quantityLabel="seeds.quantity" allowIncrease
          editLabel={stock > 0 ? 'flow.editSeeds' : 'actions.addSeeds'}
          removeLabel="flow.removeSeeds" emptyLabel="sheet.noSeeds"
          onChanged={(records) => onChanged({ seeds: records, seedStockSheetId: sheet.id })} />
        {seeds.filter((seed) => seed.notes).map((seed) => <p key={seed.id} className="flow-lot-title">{seed.notes}</p>)}
      </div>
    </section>

    <section className="sheet-stock" aria-labelledby="sheet-seedling-stock">
      <h2 id="sheet-seedling-stock" tabIndex={-1}>{t('seedbed.heading')}</h2>
      {seedlingGroups.length ? <ul className="flow-lots">
        {seedlingGroups.map((group) => <li key={group[0].id} className="flow-card">
          {group.length > 1 && <div className="flow-lot-title">
            <time dateTime={seedlingLotDate(group[0])}>{dateFormat.format(new Date(seedlingLotDate(group[0])))}</time>
            <strong>{t('seedbed.seedlingCount', { count: totalPlants(group) })}</strong>
          </div>}
          {group.map((lot) => <div key={lot.id} id={`plantel-${lot.id}`} tabIndex={-1}
            className={group.length > 1 ? 'flow-sub-lot' : undefined}>
            <QuantityEditor {...requestProps} path={`/seedlings/${lot.id}`}
              quantity={lot.quantity} quantityLabel="seedbed.seedlingCount"
              editLabel="flow.editSeedlings" removeLabel="flow.removeSeedlings"
              onEmptied={() => emptied('seedbed', 'sheet-seedling-stock')}
              onChanged={(seedling) => onChanged({ seedling })} />
            <div className="flow-lot-title">
              <LotDate date={lot.sowingDate} registrationDate={lot.registrationDate} />
              {lot.notes && <span>{lot.notes}</span>}
            </div>
            {gardens.length ? <details className="flow-transplant">
              <summary>{t('flow.transplant')}</summary>
              <TransplantForm {...requestProps} lot={lot} gardens={gardens}
                onSaved={(result) => saved(result, 'seedbed', 'flow.transplanted')} />
            </details> : <p>{t('flow.gardenRequired')}</p>}
          </div>)}
        </li>)}
      </ul> : <p className="flow-empty">{t('flow.noSeedlingRecords')}</p>}
      <ActionNotice>{notice?.section === 'seedbed' && t(notice.message)}</ActionNotice>
      <details className="flow-card sheet-stock-action">
        <summary>{t('flow.addSeedlings')}</summary>
        <div className="sheet-stock-actions">
          <section className="flow-card" aria-labelledby="sheet-sow-heading">
            <h3 id="sheet-sow-heading">{t('flow.sowFromSeedBank')}</h3>
            <p className="flow-empty">{stock > 0 ? t('flow.stock', { count: stock }) : t('flow.noSeedsToSow')}</p>
            {stock > 0 && <SowingForm {...requestProps} sheetId={sheet.id} stock={stock}
              onSaved={(result) => saved(result, 'seedbed', 'flow.sown')} />}
          </section>
          <section className="flow-card" aria-labelledby="sheet-new-seedlings-heading">
            <h3 id="sheet-new-seedlings-heading">{t('flow.newSeedling')}</h3>
            <CultivationForm {...requestProps} path="/seedlings/entry" action="flow.addSeedlings" payload={entry}
              onSaved={(result) => saved(result, 'seedbed', 'flow.seedlingsAdded')}>
              <QuantityField label="flow.plantQuantity" />
            </CultivationForm>
          </section>
        </div>
      </details>
    </section>

    <section className="sheet-stock" aria-labelledby="sheet-garden-stock">
      <h2 id="sheet-garden-stock" tabIndex={-1}>{t('garden.heading')}</h2>
      {gardenGroups.length ? <ul className="flow-lots">
        {gardenGroups.map((group) => {
          const { gardenName, transplantDate } = group[0]
          const date = transplantDate && dateFormat.format(new Date(transplantDate))
          return <li key={group[0].id} className="flow-card">
            <div className="flow-lot-title">
              <strong>{gardenName}</strong>
              {date && <time dateTime={transplantDate}>{date}</time>}
              {group.length > 1 && <strong>{t('garden.plants', {
                count: group.reduce((sum, crop) => sum + (crop.currentQuantity ?? crop.initialQuantity), 0),
              })}</strong>}
            </div>
            {group.map((crop) => <div key={crop.id} className={group.length > 1 ? 'flow-sub-lot' : undefined}>
              <QuantityEditor {...requestProps} path={`/crops/${crop.id}`}
                quantity={crop.currentQuantity ?? crop.initialQuantity} quantityLabel="garden.plants"
                editLabel="flow.editPlants" removeLabel="flow.removePlants"
                onEmptied={() => emptied('garden', 'sheet-garden-stock')}
                onChanged={(updated) => onChanged({ crop: updated })} />
              {crop.notes && <p className="flow-lot-title">{crop.notes}</p>}
            </div>)}
          </li>
        })}
      </ul> : <p className="flow-empty">{t('flow.noGardenPlantings')}</p>}
      <ActionNotice>{notice?.section === 'garden' && t(notice.message)}</ActionNotice>
      {gardens.length === 0 && <p className="flow-empty">{t('flow.gardenRequired')}</p>}
      {gardens.length > 0 ? <details className="flow-card sheet-stock-action">
        <summary>{t('flow.addToGarden')}</summary>
        <div className="sheet-stock-actions">
          <section className="flow-card" aria-labelledby="sheet-transplant-heading">
            <h3 id="sheet-transplant-heading">{t('flow.transplantFromSeedbed')}</h3>
            <InventoryPlanting gardenView hideEmptyLink inventory={{ lots, gardens, lotsStatus: 'ready' }} requestProps={requestProps}
              onSaved={(result, message) => saved(result, 'garden', message)} />
          </section>
          <section className="flow-card" aria-labelledby="sheet-new-plant-heading">
            <h3 id="sheet-new-plant-heading">{t('flow.newGardenPlant')}</h3>
            <CultivationForm {...requestProps} path="/crops/entry" action="flow.addToGarden"
              payload={(fields) => ({ ...entry(fields), gardenId: Number(fields.get('gardenId')) })}
              onSaved={(result) => saved(result, 'garden', 'flow.gardenAdded')}>
              <QuantityField label="flow.plantQuantity" />
              <GardenField gardens={gardens} />
            </CultivationForm>
          </section>
        </div>
      </details> : <details className="flow-card sheet-stock-action">
        <summary>{t('actions.createGarden')}</summary>
        <GardenForm {...requestProps} onSaved={(garden) => saved({ garden }, 'garden', 'flow.gardenCreated')} />
      </details>}
    </section>
  </div>
}
