export function validNewPassword(value) {
  return value.trim() !== '' && Array.from(value).length >= 15 && new TextEncoder().encode(value).length <= 72
}
