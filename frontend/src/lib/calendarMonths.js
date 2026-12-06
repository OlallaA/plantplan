export const calendarMonths = ['JANUARY', 'FEBRUARY', 'MARCH', 'APRIL', 'MAY', 'JUNE',
  'JULY', 'AUGUST', 'SEPTEMBER', 'OCTOBER', 'NOVEMBER', 'DECEMBER']

export function monthIndex(value) {
  const index = typeof value === 'number' ? value - 1 : calendarMonths.indexOf(value)
  return Number.isInteger(index) && index >= 0 && index < calendarMonths.length ? index : -1
}
