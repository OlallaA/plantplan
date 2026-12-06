import { useTranslation } from 'react-i18next'
import AppLink, { privacyHref, profileHref } from './AppLink.jsx'

const controller = import.meta.env.VITE_PRIVACY_CONTROLLER?.trim()
const contactEmail = import.meta.env.VITE_PRIVACY_CONTACT_EMAIL?.trim()
const configured = Boolean(controller && contactEmail)
const sections = ['account', 'location', 'providers', 'retention', 'storage', 'rights']

export function RegistrationPrivacyNotice() {
  const { t } = useTranslation()
  return <p className="registration-privacy">
    {t(configured ? 'privacy.registration' : 'privacy.registrationDemo', { controller })}{' '}
    <AppLink href={privacyHref}>{t('privacy.title')}</AppLink>
  </p>
}

export default function PrivacyPage() {
  const { t } = useTranslation()
  return <article className="cultivation-card bank-panel bank-page privacy-page" aria-labelledby="privacy-heading">
    <h1 id="privacy-heading">{t('privacy.title')}</h1>
    <section aria-labelledby="privacy-controller">
      <h2 id="privacy-controller">{t('privacy.controllerTitle')}</h2>
      {configured ? <p>{t('privacy.controllerName', { controller })}{' '}
        <a href={`mailto:${contactEmail}`}>{contactEmail}</a>
      </p> : <p>{t('privacy.demo')}</p>}
    </section>
    {sections.map((section) => <section key={section} aria-labelledby={`privacy-${section}`}>
      <h2 id={`privacy-${section}`}>{t(`privacy.${section}.title`)}</h2>
      <p>{t(`privacy.${section}.text`)}</p>
      {section === 'rights' && <p>
        <AppLink href={profileHref}>{t('privacy.profileLink')}</AppLink>{' · '}
        <a href="https://www.aepd.es/">{t('privacy.authorityLink')}</a>
      </p>}
    </section>)}
  </article>
}
