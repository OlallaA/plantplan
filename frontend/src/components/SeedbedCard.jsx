import { useTranslation } from 'react-i18next'
import { SproutMark } from './PlantIllustration.jsx'
import AppLink, { cropSheetPath, seedbedEntryId, seedbedHref } from './AppLink.jsx'
import LotDate from './LotDate.jsx'
import EmptyInventory from './EmptyInventory.jsx'
import RelatedCropSheets from './RelatedCropSheets.jsx'
import { allocatePlants, groupDatedRecords, limits, seedbedStage, seedlingLotDate, totalPlants } from '../lib/presentation.js'

export default function SeedbedCard({ seedbed, lots, status, onRetry, full = false, relatedSheets }) {
  const { t } = useTranslation()
  const live = lots !== undefined
  const germinating = live ? 0 : totalPlants(seedbed.germinating)
  const seedlings = live ? 0 : totalPlants(seedbed.seedlings)
  const Heading = full ? 'h1' : 'h2'
  const groups = live ? groupDatedRecords(lots, (lot) => lot.cropSheetId, seedlingLotDate) : []
  const visible = full ? groups : groups.slice(0, limits.seedbedLots)
  return <section className={`cultivation-card seedbed-card${live ? ' live-seedbed' : ''}`} aria-labelledby="seedbed-heading">
    <div className="card-heading">
      <Heading id="seedbed-heading">{t('seedbed.heading')}</Heading>
      {(!live || status === 'ready') && <span className="count-badge">{live
        ? t('flow.pending', { count: totalPlants(lots) }) : t('seedbed.growing', { count: germinating + seedlings })}</span>}
    </div>
    {live ? <LiveSeedbed groups={visible} status={status} onRetry={onRetry} /> : <>
    <div className="seedbed-stage">
      <h3><span className="stage-dot" aria-hidden="true" />{t('seedbed.germinating')} <span>{t('seedbed.sown', { count: germinating })}</span></h3>
      <div className="seedbed-groups">{allocatePlants(seedbed.germinating, limits.seedbedPlants).map((group) => <SeedlingGroup key={group.id} group={group} stage="seed" />)}</div>
    </div>
    <div className="seedbed-stage young-stage">
      <h3><span className="stage-dot" aria-hidden="true" />{t('seedbed.seedlings')} <span>{t('seedbed.young', { count: seedlings })}</span></h3>
      <div className="seedbed-groups">{allocatePlants(seedbed.seedlings, limits.seedbedPlants).map((group) => <SeedlingGroup key={group.id} group={group} />)}</div>
    </div>
    </>}
    {relatedSheets && <RelatedCropSheets activeHeading="sheet.activeWithoutSeedlings" {...relatedSheets} onRetry={onRetry} />}
    {!full && <div className="card-actions seedbed-actions">
      {live && groups.length > visible.length && <p className="seedbed-more">{t('seedbed.more', { count: groups.length - visible.length })}</p>}
      <AppLink className="bank-button" href={seedbedHref}>{t('actions.seedbed')}</AppLink>
      <AppLink className="bank-button bank-button-primary" href={`${seedbedHref}#${seedbedEntryId}`}>{t('flow.addSeedlings')}</AppLink>
    </div>}
  </section>
}

function LiveSeedbed({ groups, status, onRetry }) {
  const { t } = useTranslation()
  if (status === 'loading') return <p className="empty-state" role="status">{t('flow.loadingLots')}</p>
  if (status === 'error') return <div className="empty-state">
    <p role="alert">{t('flow.loadLotsError')}</p>
    <button type="button" className="bank-button" onClick={onRetry}>{t('actions.retry')}</button>
  </div>
  if (!groups.length) return <EmptyInventory illustration={<div className="seedling-tray empty-seedling-tray">
    {[0, 1, 2, 3].map((cell) => <span className="seedling-cell" key={cell} />)}
  </div>}>
    <p>{t('seedbed.emptyGuide')}</p>
  </EmptyInventory>
  const allocated = new Map(allocatePlants(groups.flat(), limits.seedbedPlants).map((lot) => [lot.id, lot]))
  return <ul className="seedbed-groups live-seedbed-groups">
    {groups.map((group) => <li className="seedbed-lot" key={group[0].id}>
      {group.length > 1 && <strong>{t('flow.pending', { count: totalPlants(group) })}</strong>}
      {group.map((lot) => <div key={lot.id} className={group.length > 1 ? 'flow-sub-lot' : undefined}>
        <SeedlingGroup group={allocated.get(lot.id)} stage={seedbedStage(lot)} countKey="flow.pending" />
        <p className="lot-date"><LotDate date={lot.sowingDate} registrationDate={lot.registrationDate} /></p>
        <AppLink className="bank-button" href={`${cropSheetPath}${lot.cropSheetId}#plantel-${lot.id}`}>{t('flow.transplant')}</AppLink>
      </div>)}
    </li>)}
  </ul>
}

function SeedlingGroup({ group, stage = 'plantlet', countKey = stage === 'seed' ? 'seedbed.sown' : 'seedbed.seedlingCount' }) {
  const { t } = useTranslation()
  return <div className={`seedling-group seedling-stage-${stage ?? 'unknown'}`}>
    {group.visible > 0 && <div className="seedling-drawings" aria-hidden="true">
      <div className="seedling-tray">
        {Array.from({ length: group.visible }, (_, index) => <span className="seedling-cell" key={index}>
          {stage === 'seed' ? <span className="seedling-seed" /> : stage && <SproutMark young={stage === 'sprout'} />}
        </span>)}
      </div>
    </div>}
    <p><strong>{group.name}</strong><span>{t(countKey, { count: group.quantity })}{group.additional > 0 && ` · ${t('common.undrawn', { count: group.additional })}`}</span></p>
    {countKey === 'flow.pending' && <span className="seedling-stage-label">{t(`seedbed.stages.${stage ?? 'unknown'}`)}</span>}
  </div>
}
