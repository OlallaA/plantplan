import { useTranslation } from 'react-i18next'
import AppLink, { cropSheetPath } from './AppLink.jsx'
import PlantIllustration from './PlantIllustration.jsx'
import { cropDisplayName } from '../lib/cropDisplayName.js'

export default function CropSheetList({ sheets, illustrated = false }) {
  const { t } = useTranslation()
  return <ul className="crop-sheet-list">{sheets.map((sheet) => <li key={sheet.id}>
    <AppLink className="bank-button" href={`${cropSheetPath}${sheet.id}`}>
      {illustrated && <span className="crop-sheet-list-art">
        <PlantIllustration catalogIconId={sheet.catalogIconId} species="generic" />
      </span>}
      <span>{cropDisplayName(sheet.name, sheet.catalogIconId, t)}{sheet.variety && ` · ${sheet.variety}`}</span>
    </AppLink>
  </li>)}</ul>
}
