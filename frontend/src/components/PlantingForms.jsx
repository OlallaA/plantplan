import CultivationForm, { GardenField, QuantityField } from './CultivationForm.jsx'

export function SowingForm({ sheetId, stock, ...requestProps }) {
  return <CultivationForm {...requestProps} path={`/crop-sheets/${sheetId}/sow`}
    action="flow.sow" conflict="flow.stockChanged"
    payload={(fields) => ({ quantity: Number(fields.get('quantity')) })}>
    <QuantityField label="seeds.quantityLabel" max={Math.min(stock, 2147483647)} />
  </CultivationForm>
}

export function TransplantForm({ lot, gardens, ...requestProps }) {
  return <CultivationForm {...requestProps} path={`/seedlings/${lot.id}/transplant`}
    action="flow.transplant" conflict="flow.lotChanged"
    payload={(fields) => ({ quantity: Number(fields.get('quantity')), gardenId: Number(fields.get('gardenId')) })}>
    <QuantityField max={lot.quantity} />
    <GardenField gardens={gardens} />
  </CultivationForm>
}
