import { useTranslation } from 'react-i18next'
import CultivationForm from './CultivationForm.jsx'
import GardenLocationFields from './GardenLocationFields.jsx'

function gardenPayload(fields) {
  const latitude = fields.get('latitude')
  const longitude = fields.get('longitude')
  return {
    name: fields.get('name').trim(),
    location: fields.get('location').trim() || null,
    latitude: latitude === '' ? null : Number(latitude),
    longitude: longitude === '' ? null : Number(longitude),
  }
}

function validateGarden({ name, latitude, longitude }, fields) {
  if (!name) return 'garden.nameRequired'
  if (fields.get('locationPending') === 'true') return 'garden.locationPending'
  if (fields.get('locationUnselected') === 'true') return 'garden.selectLocation'
  if ((latitude === null) !== (longitude === null)) return 'garden.coordinatesTogether'
}

export default function GardenForm({ garden, ...requestProps }) {
  const { t } = useTranslation()
  const editing = Boolean(garden)
  return <CultivationForm {...requestProps}
    path={editing ? '/gardens/' + garden.id : '/gardens'} method={editing ? 'PUT' : 'POST'}
    action={editing ? 'actions.saveGarden' : 'actions.createGarden'} payload={gardenPayload} validate={validateGarden}>
    <label>{t('flow.gardenName')}<input name="name" defaultValue={garden?.name} maxLength={100} required /></label>
    <GardenLocationFields garden={garden} />
  </CultivationForm>
}
