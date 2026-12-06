import { useTranslation } from 'react-i18next'
import LoginForm from './LoginForm.jsx'

export default function LandingPage({ onLogin, expired }) {
  const { t } = useTranslation()

  return <div className="landing-page">
    <div className="landing-intro">
      <img src={`${import.meta.env.BASE_URL}favicon.svg`} width="78" height="78" alt="" />
      <h1>Plant<span className="brand-light">Plan</span></h1>
      <p>{t('landing.description')}</p>
    </div>
    <LoginForm heading="h2" onLogin={onLogin} expired={expired} />
  </div>
}
