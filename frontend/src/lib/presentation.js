export const limits = Object.freeze({ seeds: 6, reminders: 3, gardenPlantsPerCrop: 12, seedbedPlants: 12, seedbedLots: 4, gardens: 2 })

// Always keep the total in text, even when the illustration budget is exhausted.
export function allocatePlants(groups, limit) {
  let remaining = Math.max(0, limit)
  return groups.map((group) => {
    const visible = Math.min(Math.max(0, group.quantity), remaining)
    remaining -= visible
    return { ...group, visible, additional: Math.max(0, group.quantity - visible) }
  })
}

export function gardenPlantGroups(crops) {
  return crops.map((crop) => {
    const visible = Math.min(crop.quantity, limits.gardenPlantsPerCrop)
    return { ...crop, visible, additional: crop.quantity - visible }
  })
}

export function seedbedStage({ sowingDate, transplantedQuantity }, today = new Date()) {
  if (!sowingDate || transplantedQuantity > 0) return 'plantlet'
  const todayStart = Date.UTC(today.getFullYear(), today.getMonth(), today.getDate())
  const sowingStart = Date.parse(`${sowingDate}T00:00:00Z`)
  if (!Number.isFinite(sowingStart) || sowingStart > todayStart) return null
  // Keep the existing age-based illustration. It does not determine readiness to transplant.
  return todayStart - sowingStart < 7 * 86400000 ? 'seed' : 'sprout'
}

export function totalPlants(groups) {
  return groups.reduce((total, group) => total + group.quantity, 0)
}

export function groupDatedRecords(records, getScope, getDate) {
  const groups = new Map()
  for (const record of records) {
    const date = getDate(record)
    const key = date ? `${getScope(record)}/${date}` : record.id
    const group = groups.get(key) ?? []
    group.push(record)
    groups.set(key, group)
  }
  return [...groups.values()]
}

export function seedlingLotDate(lot) {
  return lot.sowingDate ?? lot.registrationDate
}
