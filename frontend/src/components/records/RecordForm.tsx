import { useState } from 'react'
import type { RecordFields } from '../../types/record'

interface RecordFormProps {
  initial?: Partial<RecordFields>
  submitLabel: string
  pending: boolean
  error?: string | null
  onSubmit: (fields: RecordFields) => void
  onCancel: () => void
}

const INPUT =
  'w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary-500'
const LABEL = 'block text-xs font-semibold text-slate-600 mb-1'

/** Title / diagnosis / notes / follow-up / confidential form shared by create and edit. */
export default function RecordForm({ initial, submitLabel, pending, error, onSubmit, onCancel }: RecordFormProps) {
  const [title, setTitle] = useState(initial?.title ?? '')
  const [diagnosis, setDiagnosis] = useState(initial?.diagnosis ?? '')
  const [clinicalNotes, setClinicalNotes] = useState(initial?.clinicalNotes ?? '')
  const [followUpDate, setFollowUpDate] = useState(initial?.followUpDate ?? '')
  const [confidential, setConfidential] = useState(initial?.confidential ?? false)

  return (
    <form
      className="space-y-4"
      onSubmit={(e) => {
        e.preventDefault()
        onSubmit({
          title: title.trim(),
          diagnosis: diagnosis.trim() || undefined,
          clinicalNotes: clinicalNotes.trim() || undefined,
          followUpDate: followUpDate || null,
          confidential,
        })
      }}
    >
      <div>
        <label htmlFor="title" className={LABEL}>Title</label>
        <input id="title" required maxLength={200} value={title} onChange={(e) => setTitle(e.target.value)}
          className={INPUT} placeholder="e.g. Cardiology follow-up" />
      </div>
      <div>
        <label htmlFor="diagnosis" className={LABEL}>
          Diagnosis <span className="font-normal text-slate-400">(optional)</span>
        </label>
        <input id="diagnosis" maxLength={2000} value={diagnosis} onChange={(e) => setDiagnosis(e.target.value)}
          className={INPUT} />
      </div>
      <div>
        <label htmlFor="notes" className={LABEL}>
          Clinical notes <span className="font-normal text-slate-400">(optional)</span>
        </label>
        <textarea id="notes" rows={6} maxLength={10000} value={clinicalNotes}
          onChange={(e) => setClinicalNotes(e.target.value)} className={INPUT} />
      </div>
      <div className="grid sm:grid-cols-2 gap-4 items-end">
        <div>
          <label htmlFor="followUp" className={LABEL}>
            Follow-up date <span className="font-normal text-slate-400">(optional)</span>
          </label>
          <input id="followUp" type="date" value={followUpDate ?? ''} onChange={(e) => setFollowUpDate(e.target.value)}
            className={INPUT} />
        </div>
        <label className="flex items-start gap-2 text-sm text-slate-700 pb-2">
          <input type="checkbox" checked={confidential} onChange={(e) => setConfidential(e.target.checked)}
            className="mt-0.5 h-4 w-4 rounded border-slate-300 text-primary-600" />
          <span>
            <span className="font-semibold">Confidential</span>
            <span className="block text-xs text-slate-500">Only the patient and you can see it.</span>
          </span>
        </label>
      </div>

      <p className="text-xs text-slate-500">
        Educational prototype: enter synthetic data only. Never record real patient information.
      </p>

      {error && (
        <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">{error}</div>
      )}

      <div className="flex justify-end gap-2">
        <button type="button" onClick={onCancel} disabled={pending}
          className="px-4 py-2 text-sm font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg">
          Cancel
        </button>
        <button type="submit" disabled={pending}
          className="px-4 py-2 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 disabled:opacity-60 rounded-lg shadow-sm">
          {pending ? 'Saving…' : submitLabel}
        </button>
      </div>
    </form>
  )
}
