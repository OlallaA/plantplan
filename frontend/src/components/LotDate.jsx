import { useTranslation } from 'react-i18next'

export default function LotDate({ date, registrationDate }) {
  const { t, i18n } = useTranslation()
  const recordedDate = date ?? registrationDate
  if (!recordedDate) return <span>{t('flow.undatedLot')}</span>
  const formatter = new Intl.DateTimeFormat(i18n.resolvedLanguage, { dateStyle: 'medium', timeZone: 'UTC' })
  return <time dateTime={recordedDate}>{t(date ? 'flow.sownOn' : 'flow.registeredOn', {
    date: formatter.format(new Date(recordedDate)),
  })}</time>
}
