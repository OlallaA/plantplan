export function cropDisplayName(name, catalogIconId, t) {
  return catalogIconId === 'garlic' && /^(ajo|allo)$/i.test(name) ? t('catalog.garlicName') : name
}
