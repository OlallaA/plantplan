import { useTranslation } from 'react-i18next'
import CropSheetList from './CropSheetList.jsx'

export default function RelatedCropSheets({ activeHeading, activeSheets, archivedSheets, status, onRetry }) {
  const { t } = useTranslation()
  return <>
    {activeSheets.length > 0 && <section className="related-crop-sheets" aria-labelledby="active-sheets-heading">
      <h2 id="active-sheets-heading">{t(activeHeading)}</h2>
      <CropSheetList sheets={activeSheets} illustrated />
    </section>}
    <section className="related-crop-sheets" aria-labelledby="archive-heading">
      <h2 id="archive-heading">{t('sheet.archive')}</h2>
      {status === 'loading' ? <p role="status">{t('sheet.archiveLoading')}</p>
        : status === 'error' ? <>
          <p role="alert">{t('sheet.archiveError')}</p>
          <button type="button" className="bank-button" onClick={onRetry}>{t('actions.retry')}</button>
        </> : archivedSheets.length > 0 ? <>
          <p>{t('sheet.archiveHelp')}</p>
          <CropSheetList sheets={archivedSheets} illustrated />
        </> : <p>{t('sheet.archiveEmpty')}</p>}
    </section>
  </>
}
