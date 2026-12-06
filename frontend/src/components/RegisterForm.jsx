import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import AppLink, { loginHref } from './AppLink.jsx'
import { RegistrationPrivacyNotice } from './PrivacyPage.jsx'
import { apiRequest } from '../lib/api.js'
import { validNewPassword } from '../lib/password.js'

export default function RegisterForm({ onLogin, onRegistered }) {
  const { t } = useTranslation()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)

  async function submit(event) {
    event.preventDefault()
    const fields = new FormData(event.currentTarget)
    const name = fields.get('name').trim()
    const email = fields.get('email').trim()
    const password = fields.get('password')
    if (!name || !validNewPassword(password)) {
      setError(!name ? 'auth.nameRequired' : 'profile.invalid')
      return
    }

    setBusy(true)
    setError(null)
    try {
      await apiRequest('/auth/register', { body: { name, email, password } })
      try {
        onLogin(await apiRequest('/auth/login', { body: { email, password } }))
      } catch {
        onRegistered()
      }
    } catch (failure) {
      setError(failure.status === 400 ? 'auth.registrationInvalid' : 'auth.unavailable')
    } finally {
      setBusy(false)
    }
  }

  return <section className="cultivation-card login-card" aria-labelledby="register-heading">
    <header className="account-heading">
      <h1 id="register-heading">{t('auth.register')}</h1>
    </header>
    <div className="account-body">
      <RegistrationPrivacyNotice />
      <form className="bank-form account-form" onSubmit={submit} aria-busy={busy}>
        <fieldset disabled={busy}>
          <label>{t('profile.name')}<input name="name" autoComplete="name" maxLength={100} required /></label>
          <label>{t('auth.email')}<input name="email" type="email" autoComplete="username" maxLength={150} required /></label>
          <label>{t('auth.password')}<input name="password" type="password" autoComplete="new-password"
            maxLength={72} aria-describedby="registration-password-hint" required /></label>
          <p id="registration-password-hint" className="password-hint">{t('profile.passwordHint')}</p>
          {error && <p className="form-error" role="alert">{t(error)}</p>}
          <button type="submit" className="bank-button bank-button-primary">
            {t(busy ? 'auth.registering' : 'auth.register')}
          </button>
        </fieldset>
      </form>
      <p className="account-alternate"><AppLink href={loginHref}>{t('auth.signIn')}</AppLink></p>
    </div>
  </section>
}
