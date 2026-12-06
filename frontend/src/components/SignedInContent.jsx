import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { apiRequest } from '../lib/api.js'
import { cropDisplayName } from '../lib/cropDisplayName.js'
import Dashboard from './Dashboard.jsx'
import SeedBankPage from './SeedBankPage.jsx'
import CropSheetPage from './CropSheetPage.jsx'
import CultivationOverview from './CultivationOverview.jsx'
import { navigateTo, seedBankHref } from './AppLink.jsx'

const paths = { seeds: '/seeds', sheets: '/crop-sheets', gardens: '/gardens', crops: '/crops', seedlings: '/seedlings' }
const resources = Object.keys(paths)
const emptyInventory = {
  seeds: [], sheets: [], gardens: [], crops: [], seedlings: [],
  statuses: Object.fromEntries(resources.map((resource) => [resource, 'loading'])),
}

function upsert(items, item) {
  return items.some(({ id }) => id === item.id) ? items.map((current) => current.id === item.id ? item : current) : [...items, item]
}

export default function SignedInContent({ token, userId, page, sheetId, onSignOut }) {
  const { t } = useTranslation()
  const [inventory, setInventory] = useState(emptyInventory)
  const [requests, setRequests] = useState(resources)
  const [deletedSheet, setDeletedSheet] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    const options = { token, signal: controller.signal }
    for (const resource of requests) {
      apiRequest(paths[resource], options)
        .then((items) => {
          if (controller.signal.aborted) return
          setInventory((current) => ({ ...current, [resource]: items,
            statuses: { ...current.statuses, [resource]: 'ready' } }))
        })
        .catch((failure) => {
          if (controller.signal.aborted) return
          if (failure.status === 401) onSignOut(true, token)
          else setInventory((current) => ({ ...current, statuses: { ...current.statuses, [resource]: 'error' } }))
        })
    }
    return () => controller.abort()
  }, [requests, onSignOut, token])

  function retry() {
    const remaining = resources.filter((resource) => inventory.statuses[resource] !== 'ready')
    if (!remaining.length) return
    setInventory((current) => ({
      ...current,
      statuses: { ...current.statuses, ...Object.fromEntries(remaining.map((resource) => [resource, 'loading'])) },
    }))
    setRequests(remaining)
  }

  function statusFor(required) {
    const statuses = required.map((resource) => inventory.statuses[resource])
    if (statuses.includes('error')) return 'error'
    return statuses.includes('loading') ? 'loading' : 'ready'
  }

  function updateCultivation({ seeds = [], seedStockSheetId, seedling, crop, garden, cropSheet, deletedGardenId }) {
    setInventory((current) => ({
      ...current,
      seeds: seedStockSheetId === undefined ? seeds.reduce(upsert, current.seeds)
        : [...current.seeds.filter(({ cropSheetId }) => cropSheetId !== seedStockSheetId), ...seeds],
      seedlings: seedling ? upsert(current.seedlings, seedling) : current.seedlings,
      crops: deletedGardenId ? current.crops.filter(({ gardenId }) => gardenId !== deletedGardenId)
        : crop ? upsert(current.crops, crop) : current.crops,
      gardens: deletedGardenId ? current.gardens.filter(({ id }) => id !== deletedGardenId)
        : garden ? upsert(current.gardens, garden) : current.gardens,
      sheets: cropSheet ? upsert(current.sheets, cropSheet) : current.sheets,
    }))
  }

  function deleteSheet(id) {
    const belongsToAnotherSheet = (record) => record.cropSheetId !== id
    setInventory((current) => ({
      ...current,
      sheets: current.sheets.filter((sheet) => sheet.id !== id),
      seeds: current.seeds.filter(belongsToAnotherSheet),
      seedlings: current.seedlings.filter(belongsToAnotherSheet),
      crops: current.crops.filter(belongsToAnotherSheet),
    }))
    setDeletedSheet(true)
    navigateTo(seedBankHref, { replace: true })
  }

  const sheetById = new Map(inventory.sheets.map((sheet) => [sheet.id, sheet]))
  const stockBySheet = new Map()
  for (const seed of inventory.seeds) {
    if (seed.quantity <= 0) continue
    const sheet = sheetById.get(seed.cropSheetId)
    const stock = stockBySheet.get(seed.cropSheetId) ?? { quantity: 0, notes: [] }
    stockBySheet.set(seed.cropSheetId, {
      id: seed.cropSheetId,
      cropSheetId: seed.cropSheetId,
      name: cropDisplayName(sheet?.name ?? seed.cropSheetName, sheet?.catalogIconId, t),
      variety: sheet?.variety,
      catalogIconId: sheet?.catalogIconId,
      quantity: stock.quantity + seed.quantity,
      notes: seed.notes ? [...stock.notes, seed.notes] : stock.notes,
    })
  }
  const activeCrops = inventory.crops.filter((crop) => (crop.currentQuantity ?? crop.initialQuantity) > 0)
  const gardens = inventory.gardens.map((garden) => {
    const bySheetAndDate = new Map()
    for (const crop of activeCrops) {
      const quantity = crop.currentQuantity ?? crop.initialQuantity
      if (crop.gardenId !== garden.id) continue
      const sheet = sheetById.get(crop.cropSheetId)
      const key = `${crop.cropSheetId}-${crop.transplantDate ?? 'undated'}`
      const previous = bySheetAndDate.get(key)
      bySheetAndDate.set(key, {
        id: key, cropSheetId: crop.cropSheetId, transplantDate: crop.transplantDate,
        name: cropDisplayName(sheet?.name ?? crop.cropSheetName, sheet?.catalogIconId, t),
        catalogIconId: sheet?.catalogIconId,
        quantity: (previous?.quantity ?? 0) + quantity,
      })
    }
    return { ...garden, crops: [...bySheetAndDate.values()] }
  })
  const lots = inventory.seedlings.map((seedling) => {
    const sheet = sheetById.get(seedling.cropSheetId)
    return {
      ...seedling,
      name: cropDisplayName(sheet?.name ?? seedling.cropSheetName, sheet?.catalogIconId, t),
      variety: sheet?.variety,
      catalogIconId: sheet?.catalogIconId,
      quantity: seedling.remainingQuantity ?? (seedling.sownQuantity - (seedling.transplantedQuantity ?? 0)),
    }
  })
  const activeLots = lots.filter((lot) => lot.quantity > 0)
  const activeSheetIds = new Set([
    ...stockBySheet.keys(),
    ...activeLots.map((lot) => lot.cropSheetId),
    ...activeCrops.map((crop) => crop.cropSheetId),
  ])
  const cultivationStatus = statusFor(['sheets', 'seeds', 'seedlings', 'crops'])
  const canClassifySheets = cultivationStatus === 'ready'
  const activeSheets = canClassifySheets ? inventory.sheets.filter(({ id }) => activeSheetIds.has(id)) : []
  const archivedSheets = canClassifySheets ? inventory.sheets.filter(({ id }) => !activeSheetIds.has(id)) : []
  const seeds = [...stockBySheet.values()]
    .map((stock) => ({ ...stock, notes: stock.notes.join('\n') }))
  const viewInventory = { seeds, gardens, lots: activeLots, sheets: inventory.sheets }
  const statuses = {
    bank: statusFor(['seeds']),
    seedbed: statusFor(['seedlings']),
    gardens: statusFor(['gardens', 'crops']),
  }

  if (sheetId) {
    const id = Number(sheetId)
    const belongsToSheet = (record) => record.cropSheetId === id
    return <CropSheetPage key={sheetId} sheet={sheetById.get(id)} status={statusFor(resources)}
      token={token} onSignOut={onSignOut} onRetry={retry}
      stock={stockBySheet.get(id)?.quantity ?? 0} seeds={inventory.seeds.filter((seed) => seed.quantity > 0 && belongsToSheet(seed))}
      lots={activeLots.filter(belongsToSheet)} crops={activeCrops.filter(belongsToSheet)}
      gardens={inventory.gardens} onCultivationChange={updateCultivation} onDeleted={deleteSheet}
      onSaved={(sheet) => setInventory((current) => ({ ...current, sheets: upsert(current.sheets, sheet) }))} />
  }

  if (page === 'bank') return <SeedBankPage inventory={{ ...viewInventory, status: statuses.bank }}
    archiveStatus={cultivationStatus}
    activeSheets={activeSheets.filter(({ id }) => !stockBySheet.has(id))}
    archivedSheets={archivedSheets} deletedSheet={deletedSheet} onRetry={retry} token={token} onSignOut={onSignOut}
    onStockSaved={({ seed, cropSheet }) => {
      setDeletedSheet(false)
      updateCultivation({ seeds: [seed], cropSheet })
    }} />

  if (page === 'seedbed' || page === 'gardens') {
    const seedlingSheetIds = new Set(activeLots.map(({ cropSheetId }) => cropSheetId))
    const relatedSheets = page === 'seedbed' ? {
      status: cultivationStatus, archivedSheets,
      activeSheets: activeSheets.filter(({ id }) => !seedlingSheetIds.has(id)),
    } : undefined
    return <CultivationOverview key={page} page={page} relatedSheets={relatedSheets}
      inventory={{ ...viewInventory, status: statuses[page], lotsStatus: statuses.seedbed, stockStatus: statuses.bank }}
      onRetry={retry} token={token} onSignOut={onSignOut} onChanged={updateCultivation} />
  }

  return <Dashboard inventory={viewInventory} statuses={statuses} onRetry={retry} token={token} userId={userId}
    onSignOut={onSignOut} cultivation={{ status: cultivationStatus, activeSheets, archivedSheets }} />
}
