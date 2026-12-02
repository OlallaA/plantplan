import { useEffect, useState } from 'react'
import { apiRequest } from '../lib/api.js'
import RemindersSection from './RemindersSection.jsx'

const calendarDate = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Europe/Madrid', year: 'numeric', month: '2-digit', day: '2-digit',
})

function upcomingRange() {
  const from = calendarDate.format(new Date())
  const end = new Date(from + 'T00:00:00Z')
  end.setUTCDate(end.getUTCDate() + 29)
  return new URLSearchParams({ from, to: end.toISOString().slice(0, 10) })
}

export default function LiveReminders({ token, userId, onSignOut }) {
  const [reminders, setReminders] = useState([])
  const [status, setStatus] = useState('loading')
  const [attempt, setAttempt] = useState(0)
  const [completing, setCompleting] = useState(null)
  const [notice, setNotice] = useState(null)
  const [completeError, setCompleteError] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    const range = upcomingRange()
    apiRequest('/users/' + userId + '/reminders?' + range, { token, signal: controller.signal })
      .then((items) => {
        if (controller.signal.aborted) return
        setReminders(items.filter((item) => item.estado === 'PENDING'))
        setStatus('ready')
      })
      .catch((failure) => {
        if (controller.signal.aborted) return
        if (failure.status === 401) onSignOut(true, token)
        else setStatus('error')
      })
    function checkForNewDay() {
      if (document.visibilityState === 'visible' && calendarDate.format(new Date()) !== range.get('from')) {
        setAttempt((previous) => previous + 1)
      }
    }
    const timer = window.setInterval(checkForNewDay, 60_000)
    document.addEventListener('visibilitychange', checkForNewDay)
    return () => {
      controller.abort()
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', checkForNewDay)
    }
  }, [attempt, onSignOut, token, userId])

  function retry() {
    setStatus('loading')
    setAttempt((previous) => previous + 1)
  }

  async function complete(reminder) {
    if (completing != null) return
    setCompleting(reminder.id)
    setNotice(null)
    setCompleteError(false)
    try {
      await apiRequest('/reminders/' + reminder.id + '/complete', { token, method: 'POST' })
      setReminders((previous) => previous.filter((item) => item.id !== reminder.id))
      setNotice(reminder.tipo === 'WATERING' ? 'reminders.wateringRecorded' : 'reminders.completed')
      setAttempt((previous) => previous + 1)
    } catch (failure) {
      if (failure.status === 401) onSignOut(true, token)
      else setCompleteError(true)
    } finally {
      setCompleting(null)
    }
  }

  return <RemindersSection reminders={reminders} status={status} today={calendarDate.format(new Date())} onRetry={retry}
    onComplete={complete} completing={completing} completeError={completeError} notice={notice} />
}
