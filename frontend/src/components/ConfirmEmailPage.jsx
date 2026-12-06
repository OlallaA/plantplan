import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { apiRequest } from '../lib/api.js'
import AppLink, { homeHref, loginHref } from './AppLink.jsx'

export default function ConfirmEmailPage({ signedIn, onConfirmed }) {
  const { t } = useTranslation()
  const [token] = useState(() => window.location.hash.slice(1))
  const valid = /^[A-Za-z0-9_-]{43}$/.test(token)
  const [status, setStatus] = useState('idle')

  useEffect(() => {
    if (window.location.hash) window.history.replaceState(null, '', window.location.pathname)
  }, [])

  async function confirm(event) {
    event.preventDefault()
    if (status === 'busy' || !valid) return
    setStatus('busy')
    try {
      const userId = await apiRequest('/users/email-change/confirm', { body: { token } })
      onConfirmed(userId)
      setStatus('done')
    } catch (failure) {
      setStatus(failure.status === 400 || failure.status === 409 ? 'invalid' : 'error')
    }
  }

  return <section className="cultivation-card bank-panel bank-page not-found-card" aria-labelledby="email-confirm-heading">
    <h1 id="email-confirm-heading">{t('profile.confirmEmail')}</h1>
    {status === 'done' ? <p className="mt-3" role="status">{t('profile.emailConfirmed')}</p>
      : !valid || status === 'invalid' ? <p className="form-error mt-3" role="alert">{t('profile.emailLinkInvalid')}</p>
        : <form className="bank-form account-form" onSubmit={confirm} aria-busy={status === 'busy'}>
          <fieldset>
            <p>{t('profile.emailConfirmPrompt')}</p>
            {status === 'error' && <p className="form-error" role="alert">{t('profile.emailConfirmError')}</p>}
            <button type="submit" className="bank-button bank-button-primary" disabled={status === 'busy'}>
              {t(status === 'busy' ? 'actions.saving' : 'profile.confirmEmail')}
            </button>
          </fieldset>
        </form>}
    <AppLink className="bank-button mt-3" href={signedIn ? homeHref : loginHref}>
      {t(signedIn ? 'actions.backToDashboard' : 'auth.signIn')}
    </AppLink>
  </section>
}
