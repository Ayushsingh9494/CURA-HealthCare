import type { OcrStatus, VerificationStatus } from '../../types/prescription'

const BADGE = 'inline-block text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full border'

const VERIFICATION: Record<VerificationStatus, [string, string]> = {
  UNVERIFIED: ['Awaiting verification', 'bg-warning-50 text-warning-600 border-warning-500/30'],
  VERIFIED: ['Verified', 'bg-success-50 text-success-600 border-success-500/30'],
  FLAGGED: ['Flagged', 'bg-danger-50 text-danger-600 border-danger-500/30'],
}

const OCR: Record<OcrStatus, [string, string]> = {
  NOT_REQUESTED: ['OCR not run', 'bg-slate-50 text-slate-500 border-slate-200'],
  PROCESSING: ['OCR running', 'bg-primary-50 text-primary-700 border-primary-200'],
  COMPLETED: ['OCR done', 'bg-slate-50 text-slate-600 border-slate-200'],
  FAILED: ['OCR failed', 'bg-danger-50 text-danger-600 border-danger-500/30'],
}

export function VerificationBadge({ status }: { status: VerificationStatus }) {
  const [label, cls] = VERIFICATION[status]
  return <span className={`${BADGE} ${cls}`}>{label}</span>
}

export function OcrBadge({ status }: { status: OcrStatus }) {
  const [label, cls] = OCR[status]
  return <span className={`${BADGE} ${cls}`}>{label}</span>
}
