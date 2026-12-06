import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { apiRequest } from '../lib/api.js'
import AppLink, { homeHref } from './AppLink.jsx'
import ReminderIcon from './ReminderIcon.jsx'
import EmptyInventory from './EmptyInventory.jsx'

export default function CompletedRemindersPage({ token, userId, onSignOut }) {
  const { t, i18n } = useTranslation()
  const [page, setPage] = useState(0)
  const [attempt, setAttempt] = useState(0)
  const [history, setHistory] = useState({ status: 'loading', items: [], hasMore: false })
  const dateFormat = new Intl.DateTimeFormat(i18n.resolvedLanguage, { dateStyle: 'long', timeZone: 'UTC' })

  useEffect(() => {
    const controller = new AbortController()
    apiRequest('/users/' + userId + '/reminders/completed?page=' + page, { token, signal: controller.signal })
      .then(({ items, hasMore }) => {
        if (!controller.signal.aborted) setHistory({ status: 'ready', items, hasMore })
      })
      .catch((failure) => {
        if (controller.signal.aborted) return
        if (failure.status === 401) onSignOut(true, token)
        else setHistory({ status: 'error', items: [], hasMore: false })
      })
    return () => controller.abort()
  }, [attempt, onSignOut, page, token, userId])

  function openPage(nextPage) {
    setHistory({ status: 'loading', items: [], hasMore: false })
    setPage(nextPage)
    setAttempt((previous) => previous + 1)
  }

  return <div className="bank-page">
    <AppLink className="bank-button" href={homeHref}>← {t('actions.backToDashboard')}</AppLink>
    <section className="cultivation-card bank-panel completed-reminders" aria-labelledby="completed-reminders-heading">
      <h1 id="completed-reminders-heading">{t('reminders.historyHeading')}</h1>
      {history.status === 'loading' ? <p className="empty-reminders" role="status">{t('reminders.loading')}</p>
        : history.status === 'error' ? <div className="empty-reminders">
          <p role="alert">{t('reminders.loadError')}</p>
          <button className="bank-button" type="button" onClick={() => openPage(page)}>{t('actions.retry')}</button>
        </div>
        : history.items.length === 0 ? <EmptyInventory illustration={<span className="task-icon empty-history-icon">✓</span>}>
          <p>{t('reminders.historyEmpty')}</p>
        </EmptyInventory>
        : <ul className="reminder-list">
          {history.items.map(({ id, tipo, cropSheetName, gardenName, title, completedAt, scheduledDate }) => {
            const date = (completedAt ?? scheduledDate).slice(0, 10)
            return <li key={id} className="reminder">
              <ReminderIcon type={tipo} />
              <div className="reminder-description">
                <span className="reminder-task">{t(`reminders.types.${tipo}`)}</span>
                <strong>{cropSheetName ?? title}</strong>
                {gardenName && <span className="reminder-garden">{gardenName}</span>}
                <time className="reminder-garden" dateTime={completedAt ?? scheduledDate}>
                  {dateFormat.format(new Date(date + 'T00:00:00Z'))}
                </time>
              </div>
            </li>
          })}
        </ul>}
      {(page > 0 || history.hasMore) && <nav className="reminder-actions" aria-label={t('reminders.historyHeading')}>
        <button className="bank-button" type="button" disabled={page === 0 || history.status === 'loading'}
          onClick={() => openPage(page - 1)}>{t('reminders.historyNewer')}</button>
        <button className="bank-button" type="button" disabled={!history.hasMore}
          onClick={() => openPage(page + 1)}>{t('reminders.historyOlder')}</button>
      </nav>}
    </section>
  </div>
}
