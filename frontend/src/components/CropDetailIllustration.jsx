import { useState } from 'react'
import { hasCatalogIcon } from './CatalogIcon.jsx'
import PlantIllustration from './PlantIllustration.jsx'

export default function CropDetailIllustration({ crop }) {
  const [unavailable, setUnavailable] = useState(null)
  return <span className="crop-feature-art" aria-hidden="true">
    {hasCatalogIcon(crop) && unavailable !== crop
      ? <img src={`${import.meta.env.BASE_URL}crops/${crop}.svg`} alt="" width="120" height="120"
        onError={() => setUnavailable(crop)} />
      : <PlantIllustration catalogIconId={crop} species="generic" />}
  </span>
}
