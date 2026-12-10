import AppLink, { cropSheetPath } from './AppLink.jsx'
import PlantIllustration from './PlantIllustration.jsx'

export default function CropSheetList({ sheets, illustrated = false }) {
  return <ul className="crop-sheet-list">{sheets.map((sheet) => <li key={sheet.id}>
    <AppLink className="bank-button" href={`${cropSheetPath}${sheet.id}`}>
      {illustrated && <span className="crop-sheet-list-art">
        <PlantIllustration catalogIconId={sheet.catalogIconId} species="generic" />
      </span>}
      <span>{sheet.name}{sheet.variety && ` · ${sheet.variety}`}</span>
    </AppLink>
  </li>)}</ul>
}
