import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import AppLink, { catalogHref } from './AppLink.jsx'
import { getDemoData, scenarios } from '../data/demoData.js'
import RemindersSection from './RemindersSection.jsx'
import LiveReminders from './LiveReminders.jsx'
import SeedBankCard from './SeedBankCard.jsx'
import SeedbedCard from './SeedbedCard.jsx'
import GardenCard from './GardenCard.jsx'
import CropSheetList from './CropSheetList.jsx'

export default function Dashboard({ inventory, statuses, onRetry, token, userId, onSignOut, cultivation }) {
  const { t } = useTranslation()
  const [scenario, setScenario] = useState('one')
  const { seeds, seedbed, gardens, reminders } = getDemoData(t)
  const displayedGardens = scenario === 'none' ? [] : scenario === 'many' ? gardens : gardens.slice(0, 1)

  return <>
    <h1 className="sr-only">PlantPlan</h1>
    {token ? <LiveReminders token={token} userId={userId} onSignOut={onSignOut} />
      : <RemindersSection reminders={scenario === 'quiet' ? [] : reminders} />}
    <GardenCard gardens={inventory?.gardens ?? displayedGardens} status={statuses?.gardens} onRetry={onRetry}
      token={token} onSignOut={onSignOut} />
    <div className="dashboard-catalog">
      <AppLink className="bank-button bank-button-primary dashboard-catalog-link" href={catalogHref}>
        {t('catalog.heading')} <span aria-hidden="true">→</span>
      </AppLink>
    </div>
    <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
      <SeedbedCard seedbed={seedbed} lots={inventory?.lots} status={statuses?.seedbed} onRetry={onRetry} />
      <SeedBankCard seeds={inventory?.seeds ?? seeds} status={statuses?.bank} onRetry={onRetry} />
    </div>
    {cultivation && <DashboardCultivation {...cultivation} onRetry={onRetry} />}
    {!inventory && <aside className="demo-controls" aria-labelledby="demo-controls-heading">
      <div><h2 id="demo-controls-heading">{t('demo.heading')}</h2><p>{t('demo.noSave')}</p></div>
      <div className="scenario-field">
        <label htmlFor="scenario">{t('demo.scenario')}</label>
        <select id="scenario" value={scenario} onChange={(event) => setScenario(event.target.value)}>
          {scenarios.map((item) => <option value={item} key={item}>{t(`demo.scenarios.${item}`)}</option>)}
        </select>
      </div>
      <p className="sr-only" role="status">{t('demo.scenarioStatus', {
        scenario: t(`demo.scenarios.${scenario}`),
        gardens: t('garden.count', { count: displayedGardens.length }),
      })}</p>
    </aside>}
  </>
}

function DashboardCultivation({ status, activeSheets, archivedSheets, onRetry }) {
  const { t } = useTranslation()
  return <div className="mt-6 grid grid-cols-1 gap-6 lg:grid-cols-2">
    <section className="cultivation-card bank-panel" aria-labelledby="my-cultivation-heading">
      <h2 id="my-cultivation-heading">{t('sheet.myCultivation')}</h2>
      {status === 'loading' ? <p className="empty-state" role="status">{t('sheet.cultivationLoading')}</p>
        : status === 'error' ? <div className="empty-state">
          <p role="alert">{t('sheet.cultivationError')}</p>
          <button type="button" className="bank-button" onClick={onRetry}>{t('actions.retry')}</button>
        </div> : activeSheets.length > 0 ? <CropSheetList sheets={activeSheets} illustrated />
          : <p className="empty-state">{t('sheet.activeEmpty')}</p>}
    </section>
    <section className="cultivation-card bank-panel" aria-labelledby="inactive-cultivation-heading">
      <h2 id="inactive-cultivation-heading">{t('sheet.inactiveCultivation')}</h2>
      {status === 'ready' && (archivedSheets.length > 0 ? <CropSheetList sheets={archivedSheets} illustrated />
        : <p className="empty-state">{t('sheet.inactiveEmpty')}</p>)}
    </section>
  </div>
}
