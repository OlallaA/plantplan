import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { apiRequest } from '../lib/api.js'
import { validNewPassword } from '../lib/password.js'
import ActionNotice from './ActionNotice.jsx'

export default function ProfilePage({ session, onSignOut, onPasswordChanged, onProfileUpdated }) {
  const { t } = useTranslation()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)

  async function submit(event) {
    event.preventDefault()
    const form = event.currentTarget
    const fields = new FormData(form)
    const newPassword = fields.get('newPassword')
    setError(null)

    if (newPassword !== fields.get('confirmation')) {
      setError('profile.mismatch')
      return
    }
    if (!validNewPassword(newPassword)) {
      setError('profile.invalid')
      return
    }

    setBusy(true)
    try {
      await apiRequest('/users/me/password', {
        token: session.token,
        method: 'PUT',
        body: { currentPassword: fields.get('currentPassword'), newPassword },
      })
      onPasswordChanged(session.token)
    } catch (failure) {
      if (failure.status === 401) onSignOut(true, session.token)
      else if (failure.status === 403) setError('profile.incorrect')
      else if (failure.status === 400) setError('profile.invalid')
      else setError('profile.unavailable')
    } finally {
      setBusy(false)
    }
  }

  return <section className="bank-page profile-page" aria-labelledby="profile-heading">
    <div className="cultivation-card bank-panel profile-details">
      <h1 id="profile-heading">{t('profile.heading')}</h1>
      <dl className="catalog-facts">
        <div><dt>{t('profile.name')}</dt><dd>{session.user.name}</dd></div>
        <div><dt>{t('auth.email')}</dt><dd>{session.user.email}</dd></div>
      </dl>
    </div>
    <ProfileContact session={session} onSignOut={onSignOut} onProfileUpdated={onProfileUpdated} />
    <section className="cultivation-card bank-panel" aria-labelledby="password-heading">
      <h2 id="password-heading">{t('profile.changePassword')}</h2>
      <form className="bank-form account-form" onSubmit={submit} aria-busy={busy}>
        <fieldset disabled={busy}>
          <label>{t('profile.currentPassword')}
            <input name="currentPassword" type="password" autoComplete="current-password" maxLength={100} required />
          </label>
          <label>{t('profile.newPassword')}
            <input name="newPassword" type="password" autoComplete="new-password" maxLength={72}
              aria-describedby="password-hint" required />
          </label>
          <p id="password-hint" className="password-hint">{t('profile.passwordHint')}</p>
          <label>{t('profile.confirmPassword')}
            <input name="confirmation" type="password" autoComplete="new-password" maxLength={72} required />
          </label>
          {error && <p className="form-error" role="alert">{t(error)}</p>}
          <button type="submit" className="bank-button bank-button-primary">
            {t(busy ? 'profile.saving' : 'profile.changePassword')}
          </button>
        </fieldset>
      </form>
    </section>
  </section>
}

function ProfileContact({ session, onSignOut, onProfileUpdated }) {
  const { t, i18n } = useTranslation()
  const [name, setName] = useState(session.user.name)
  const [busy, setBusy] = useState(null)
  const [feedback, setFeedback] = useState(null)

  async function submit(event, changingEmail) {
    event.preventDefault()
    if (busy) return
    const form = event.currentTarget
    const fields = new FormData(form)
    const action = changingEmail ? 'email' : 'name'
    setBusy(action)
    setFeedback(null)
    try {
      if (changingEmail) {
        const email = fields.get('email').trim()
        await apiRequest('/users/me/email-change', { token: session.token,
          body: { email, language: i18n.resolvedLanguage } })
        form.reset()
        setFeedback({ action, message: 'profile.emailSent', email })
      } else {
        const user = await apiRequest('/users/me/name', { token: session.token, method: 'PUT', body: { name: name.trim() } })
        setName(user.name)
        onProfileUpdated(session.token, user)
        setFeedback({ action, message: 'profile.nameSaved' })
      }
    } catch (failure) {
      if (failure.status === 401) {
        onSignOut(true, session.token)
      } else {
        const emailErrors = {
          400: 'profile.emailInvalid', 409: 'profile.emailUnavailable',
          429: 'profile.emailRetry', 503: 'profile.emailDeliveryFailed',
        }
        setFeedback({ action, error: changingEmail
          ? emailErrors[failure.status] ?? 'profile.emailDeliveryFailed' : 'profile.nameSaveError' })
      }
    } finally {
      setBusy(null)
    }
  }

  return <section className="cultivation-card bank-panel" aria-labelledby="edit-profile-heading">
    <h2 id="edit-profile-heading">{t('profile.editProfile')}</h2>
    <form className="bank-form account-form" onSubmit={(event) => submit(event, false)} aria-busy={busy === 'name'}>
      <fieldset disabled={busy !== null}>
        <label>{t('profile.name')}<input name="name" autoComplete="name" maxLength={100} required value={name}
          onChange={(event) => setName(event.target.value)} /></label>
        {feedback?.action === 'name' && feedback.error && <p className="form-error" role="alert">{t(feedback.error)}</p>}
        <ActionNotice>{feedback?.action === 'name' && feedback.message && t(feedback.message)}</ActionNotice>
        <button type="submit" className="bank-button bank-button-primary"
          disabled={!name.trim() || name.trim() === session.user.name}>{t(busy === 'name' ? 'actions.saving' : 'profile.saveName')}</button>
      </fieldset>
    </form>
    <h3 className="profile-email-heading">{t('profile.changeEmail')}</h3>
    <form className="bank-form account-form" onSubmit={(event) => submit(event, true)} aria-busy={busy === 'email'}>
      <fieldset disabled={busy !== null}>
        <label>{t('profile.newEmail')}<input name="email" type="email" autoComplete="email" maxLength={150}
          aria-describedby="profile-email-help" required /></label>
        <p id="profile-email-help" className="password-hint">{t('profile.emailHelp')}</p>
        {feedback?.action === 'email' && feedback.error && <p className="form-error" role="alert">{t(feedback.error)}</p>}
        <ActionNotice>{feedback?.action === 'email' && feedback.message && t(feedback.message, { email: feedback.email })}</ActionNotice>
        <button type="submit" className="bank-button bank-button-primary">
          {t(busy === 'email' ? 'actions.saving' : 'profile.sendEmailConfirmation')}
        </button>
      </fieldset>
    </form>
  </section>
}
