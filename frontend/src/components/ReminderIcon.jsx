import { TaskIcon } from './PlantIllustration.jsx'

const taskIcons = {
  WATERING: 'watering',
  SOWING_START: 'sowing',
  SOWING_END_WARNING: 'sowing',
  TRANSPLANT_START: 'transplant',
  TRANSPLANT_AFTER_SOWING: 'transplant',
  TRANSPLANT_END_WARNING: 'transplant',
}

export default function ReminderIcon({ type }) {
  const icon = taskIcons[type]
  return <span className={`task-icon task-${icon}`} aria-hidden="true"><TaskIcon type={icon} /></span>
}
