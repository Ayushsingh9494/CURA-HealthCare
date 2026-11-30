import type { AppointmentStatus, SlotType } from '../../types/appointment'

const STATUS_STYLES: Record<AppointmentStatus, string> = {
  PENDING: 'bg-warning-50 text-warning-600 border-warning-500/30',
  CONFIRMED: 'bg-success-50 text-success-600 border-success-500/30',
  CANCELLED: 'bg-slate-100 text-slate-500 border-slate-300',
  COMPLETED: 'bg-primary-50 text-primary-700 border-primary-200',
  NO_SHOW: 'bg-danger-50 text-danger-600 border-danger-500/30',
}

const BADGE = 'inline-block text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full border'

export function StatusBadge({ status }: { status: AppointmentStatus }) {
  return <span className={`${BADGE} ${STATUS_STYLES[status]}`}>{status.replace('_', ' ')}</span>
}

export function SlotTypeBadge({ type }: { type: SlotType }) {
  return type === 'VIDEO' ? (
    <span className={`${BADGE} bg-primary-50 text-primary-700 border-primary-200`}>Video</span>
  ) : (
    <span className={`${BADGE} bg-slate-50 text-slate-600 border-slate-200`}>In person</span>
  )
}
