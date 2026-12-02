import { useLayoutEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { limits } from '../lib/presentation.js'
import AppLink, { completedRemindersHref } from './AppLink.jsx'
import { TaskIcon } from './PlantIllustration.jsx'
import PendingAction from './PendingAction.jsx'

const taskIcons = {
  WATERING: 'watering',
  SOWING_START: 'sowing',
  SOWING_END_WARNING: 'sowing',
  TRANSPLANT_START: 'transplant',
  TRANSPLANT_END_WARNING: 'transplant',
}

export default function RemindersSection({ reminders, status = 'ready', today, onRetry, onComplete, completing,
  completeError, notice }) {
  const { t, i18n } = useTranslation()
  const [showAll, setShowAll] = useState(false)
  const heading = useRef(null)
  const demo = !onComplete
  const dates = new Intl.DateTimeFormat(i18n.resolvedLanguage, { day: 'numeric', month: 'short', timeZone: 'UTC' })
  const visible = showAll ? reminders : reminders.slice(0, limits.reminders)

  useLayoutEffect(() => {
    if (notice && document.activeElement === document.body) heading.current?.focus()
  }, [notice])

  return <section aria-labelledby="reminders-heading" className="reminders-section">
    <div className="section-line">
      <h2 id="reminders-heading" ref={heading} tabIndex={-1}>{t('reminders.heading')}</h2>
      {demo ? <PendingAction screen="reminders" /> : <div className="reminder-actions">
        {reminders.length > limits.reminders && status === 'ready' &&
          <button type="button" className="bank-button" onClick={() => setShowAll((previous) => !previous)}
            aria-expanded={showAll}>{t(showAll ? 'reminders.showFewer' : 'actions.reminders')}</button>}
        <AppLink className="bank-button" href={completedRemindersHref}>{t('reminders.viewCompleted')}</AppLink>
      </div>}
    </div>
    {status === 'loading' ? <p className="empty-reminders" role="status">{t('reminders.loading')}</p>
      : status === 'error' ? <div className="empty-reminders">
        <p role="alert">{t('reminders.loadError')}</p>
        <button type="button" className="bank-button" onClick={onRetry}>{t('actions.retry')}</button>
      </div>
      : reminders.length === 0 ? <p className="empty-reminders">{t(demo ? 'reminders.empty' : 'reminders.emptyUpcoming')}</p> :
      <ul className="reminder-list">
        {visible.map((reminder) => {
          const { id, tipo, scheduledDate, cropSheetName, gardenName, wateringWeather } = reminder
          const icon = taskIcons[tipo]
          const date = dates.format(new Date(scheduledDate))
          const deferred = wateringWeather === 'DEFERRED_BY_RAIN'
          const future = !demo && !deferred && scheduledDate > today
          const task = t(future && tipo === 'WATERING' ? 'reminders.nextWatering' : `reminders.types.${tipo}`)
          return <li key={id} className="reminder" data-reminder-id={id}>
            <span className={`task-icon task-${icon}`}><TaskIcon type={icon} /></span>
            <div className="reminder-description">
              <span className="reminder-task">{task} {!deferred && <time dateTime={scheduledDate}>{date}</time>}</span>
              <strong>{cropSheetName}</strong>
              {gardenName && <span className="reminder-garden">{gardenName}</span>}
              {deferred && <p className="reminder-weather">{t('reminders.rainDeferred', { date })}</p>}
              {wateringWeather === 'UNVERIFIED' && <p className="reminder-weather">{t('reminders.weatherUnverified')}</p>}
              {deferred && <button type="button" className="bank-button reminder-override" aria-disabled={completing != null}
                aria-label={t('reminders.wateredAnywayLabel', { crop: cropSheetName })}
                onClick={() => { if (completing == null) onComplete(reminder) }}>{t('reminders.wateredAnyway')}</button>}
            </div>
            {!deferred && !future && <button className="complete-reminder" type="button" disabled={demo}
              aria-disabled={!demo && completing != null}
              aria-label={t(demo ? 'reminders.completeLabel' : 'reminders.markDone', { task, crop: cropSheetName })}
              onClick={() => { if (completing == null) onComplete?.(reminder) }}>
              <svg viewBox="0 0 20 20" aria-hidden="true" focusable="false"><path d="m5 10 3 3 7-7" fill="none" stroke="currentColor" strokeWidth="1.5" /></svg>
              {!demo && <span className="reminder-tooltip" aria-hidden="true">{t('reminders.completeTooltip')}</span>}
            </button>}
          </li>
        })}
      </ul>}
    {demo && <p className="reminders-note">{t('reminders.demoNote')}</p>}
    {notice && <p className="reminders-note" role="status">{t(notice)}</p>}
    {completeError && <p className="form-error" role="alert">{t('reminders.completeError')}</p>}
  </section>
}
