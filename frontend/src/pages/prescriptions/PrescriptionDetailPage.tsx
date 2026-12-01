import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  addItem,
  fetchPrescription,
  fetchPrescriptionImage,
  runOcr,
  updateItem,
  verifyPrescription,
} from '../../api/prescriptions'
import { useAuthStore } from '../../store/authStore'
import type { ItemPayload, Prescription, PrescriptionItem } from '../../types/prescription'
import { apiErrorMessage, formatDateTime } from '../../lib/format'
import { OcrBadge, VerificationBadge } from '../../components/prescriptions/PrescriptionBadges'

const INPUT =
  'w-full rounded-lg border border-slate-300 px-2.5 py-1.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary-500'

function ItemEditor({ initial, submitLabel, pending, onSubmit, onCancel }: {
  initial?: PrescriptionItem
  submitLabel: string
  pending: boolean
  onSubmit: (p: ItemPayload) => void
  onCancel: () => void
}) {
  const [f, setF] = useState({
    medicineName: initial?.medicineName ?? '',
    dosage: initial?.dosage ?? '',
    frequency: initial?.frequency ?? '',
    duration: initial?.duration ?? '',
    instructions: initial?.instructions ?? '',
  })
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value })
  return (
    <form
      className="grid grid-cols-2 md:grid-cols-6 gap-2 items-end"
      onSubmit={(e) => {
        e.preventDefault()
        onSubmit({ ...f, medicineName: f.medicineName.trim() })
      }}
    >
      <label className="col-span-2 text-xs font-semibold text-slate-600">Medicine
        <input aria-label="Medicine" required maxLength={255} value={f.medicineName} onChange={set('medicineName')} className={INPUT} />
      </label>
      <label className="text-xs font-semibold text-slate-600">Dosage
        <input aria-label="Dosage" maxLength={100} value={f.dosage} onChange={set('dosage')} className={INPUT} />
      </label>
      <label className="text-xs font-semibold text-slate-600">Frequency
        <input aria-label="Frequency" maxLength={100} value={f.frequency} onChange={set('frequency')} className={INPUT} />
      </label>
      <label className="text-xs font-semibold text-slate-600">Duration
        <input aria-label="Duration" maxLength={100} value={f.duration} onChange={set('duration')} className={INPUT} />
      </label>
      <label className="text-xs font-semibold text-slate-600">Instructions
        <input aria-label="Instructions" maxLength={1000} value={f.instructions} onChange={set('instructions')} className={INPUT} />
      </label>
      <div className="col-span-2 md:col-span-6 flex justify-end gap-2">
        <button type="button" onClick={onCancel} disabled={pending}
          className="px-3 py-1.5 text-xs font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg">Cancel</button>
        <button type="submit" disabled={pending}
          className="px-3 py-1.5 text-xs font-semibold text-white bg-primary-600 hover:bg-primary-700 disabled:opacity-60 rounded-lg">
          {pending ? 'Saving…' : submitLabel}
        </button>
      </div>
    </form>
  )
}

function ImagePreview({ prescription }: { prescription: Prescription }) {
  // React Query de-duplicates the request (one audited download per view, even under StrictMode).
  const { data: blob, error } = useQuery({
    queryKey: ['prescription-image', prescription.id],
    queryFn: () => fetchPrescriptionImage(prescription.id),
    staleTime: Infinity,
  })
  const [url, setUrl] = useState<string | null>(null)
  useEffect(() => {
    if (!blob) return
    const objectUrl = URL.createObjectURL(blob)
    setUrl(objectUrl)
    return () => URL.revokeObjectURL(objectUrl)
  }, [blob])

  if (error) return <p className="text-sm text-danger-600">{apiErrorMessage(error, 'Could not load image')}</p>
  if (!url) return <p className="text-sm text-slate-500">Loading image…</p>
  return prescription.imageContentType === 'application/pdf' ? (
    <a href={url} target="_blank" rel="noreferrer" className="text-sm font-semibold text-primary-600">
      Open {prescription.originalFilename} (PDF)
    </a>
  ) : (
    <img src={url} alt={`Original prescription ${prescription.originalFilename ?? ''}`}
      className="max-h-96 rounded-lg border border-slate-200 object-contain bg-slate-50" />
  )
}

export default function PrescriptionDetailPage() {
  const id = Number(useParams().id)
  const { user } = useAuthStore()
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState<number | 'new' | null>(null)
  const [flagNotes, setFlagNotes] = useState('')
  const [showRaw, setShowRaw] = useState(false)

  const query = useQuery({ queryKey: ['prescription', id], queryFn: () => fetchPrescription(id), enabled: id > 0 })
  const p = query.data
  const isAuthorDoctor = !!p && user?.role === 'DOCTOR' && p.doctorUserId === user.id
  const locked = p?.verificationStatus === 'VERIFIED'
  const canEdit = isAuthorDoctor && !locked

  const onSaved = (updated: Prescription) => {
    queryClient.setQueryData(['prescription', id], updated)
    queryClient.invalidateQueries({ queryKey: ['prescriptions'] })
    setEditing(null)
  }
  const ocr = useMutation({ mutationFn: () => runOcr(id), onSuccess: onSaved })
  const saveItem = useMutation({
    mutationFn: ({ itemId, payload }: { itemId: number | 'new'; payload: ItemPayload }) =>
      itemId === 'new' ? addItem(id, payload) : updateItem(id, itemId, payload),
    onSuccess: onSaved,
  })
  const decide = useMutation({
    mutationFn: ({ status, notes }: { status: 'VERIFIED' | 'FLAGGED'; notes?: string }) =>
      verifyPrescription(id, status, notes),
    onSuccess: (u) => {
      onSaved(u)
      setFlagNotes('')
    },
  })
  const anyError = ocr.error ?? saveItem.error ?? decide.error

  if (query.isLoading) return <p className="max-w-5xl mx-auto px-4 py-8 text-sm text-slate-500">Loading prescription…</p>
  if (query.isError || !p) {
    return (
      <div className="max-w-5xl mx-auto px-4 py-8 space-y-3">
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          {apiErrorMessage(query.error, 'Prescription not found')}
        </div>
        <Link to="/records" className="text-sm font-semibold text-primary-600">← Records</Link>
      </div>
    )
  }

  const included = p.items.filter((i) => !i.excluded).length

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div>
        <Link to={`/records/${p.recordId}`} className="text-xs font-semibold text-primary-600 hover:text-primary-700">
          ← {p.recordTitle}
        </Link>
        <h1 className="text-2xl font-bold text-slate-900 tracking-tight mt-1 flex flex-wrap items-center gap-2">
          Prescription #{p.id}
          <VerificationBadge status={p.verificationStatus} />
          {p.hasImage && <OcrBadge status={p.ocrStatus} />}
        </h1>
        <p className="text-sm text-slate-500 mt-1">
          {p.patientName ?? `Patient #${p.patientId}`} · {p.doctorName ?? 'Unknown doctor'} · created {formatDateTime(p.createdAt)}
        </p>
        {p.notes && <p className="text-sm text-slate-600 mt-1">Notes: {p.notes}</p>}
      </div>

      <div className="rounded-xl bg-warning-50 border border-warning-500/30 p-3 text-xs text-warning-600">
        Educational prototype with synthetic data. Medicines read by OCR are AI-assisted proposals and are not part of
        the prescription until the doctor verifies them. Generic names come from a small sample list.
      </div>

      {p.verificationStatus !== 'UNVERIFIED' && (
        <div className={`rounded-xl border p-4 text-sm ${p.verificationStatus === 'VERIFIED'
          ? 'bg-success-50 border-success-500/30 text-success-600' : 'bg-danger-50 border-danger-500/30 text-danger-700'}`}>
          {p.verificationStatus === 'VERIFIED' ? 'Verified' : 'Flagged'} by {p.verifiedByName ?? 'doctor'}
          {p.verifiedAt ? ` on ${formatDateTime(p.verifiedAt)}` : ''}.
          {p.verificationNotes && <span className="block mt-1">Notes: {p.verificationNotes}</span>}
        </div>
      )}

      {anyError && (
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          {apiErrorMessage(anyError)}
        </div>
      )}

      <div className="grid lg:grid-cols-5 gap-6 items-start">
        {p.hasImage && (
          <section className="lg:col-span-2 bg-white rounded-2xl border border-slate-200 p-5 shadow-sm space-y-3">
            <h2 className="font-bold text-slate-900">Original image</h2>
            <ImagePreview prescription={p} />
            <p className="text-xs text-slate-400">{p.originalFilename} · stored once, never replaced</p>
            {isAuthorDoctor && (p.ocrStatus === 'NOT_REQUESTED' || p.ocrStatus === 'FAILED') && !locked && (
              <button type="button" onClick={() => ocr.mutate()} disabled={ocr.isPending}
                className="w-full px-4 py-2 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 disabled:opacity-60 rounded-lg shadow-sm">
                {ocr.isPending ? 'Reading prescription…' : p.ocrStatus === 'FAILED' ? 'Retry OCR' : 'Read with OCR'}
              </button>
            )}
            {p.ocrStatus === 'FAILED' && p.ocrError && (
              <p className="text-sm text-danger-600">OCR failed: {p.ocrError}. You can retry or add the medicines manually.</p>
            )}
            {p.ocrStatus === 'COMPLETED' && (
              <p className="text-xs text-slate-500">
                Read by {p.ocrProvider}{p.ocrConfidence != null ? ` · average confidence ${Number(p.ocrConfidence).toFixed(0)}%` : ''}
                {p.ocrRawText && (
                  <button type="button" onClick={() => setShowRaw(!showRaw)} className="ml-2 font-semibold text-primary-600">
                    {showRaw ? 'Hide text' : 'Show text'}
                  </button>
                )}
              </p>
            )}
            {showRaw && p.ocrRawText && (
              <pre className="text-xs whitespace-pre-wrap bg-slate-50 border border-slate-200 rounded-lg p-3 text-slate-700">{p.ocrRawText}</pre>
            )}
          </section>
        )}

        <section className={`${p.hasImage ? 'lg:col-span-3' : 'lg:col-span-5'} bg-white rounded-2xl border border-slate-200 p-5 shadow-sm space-y-4`}>
          <div className="flex items-center justify-between">
            <h2 className="font-bold text-slate-900">Medicines</h2>
            {canEdit && editing === null && (
              <button type="button" onClick={() => setEditing('new')}
                className="px-3 py-1.5 text-xs font-semibold text-primary-700 bg-primary-50 hover:bg-primary-100 rounded-lg border border-primary-200">
                Add medicine
              </button>
            )}
          </div>

          {p.itemsHidden ? (
            <p className="text-sm text-slate-600">
              Your doctor is reviewing this prescription. The medicines will appear here once it is verified.
            </p>
          ) : (
            <>
              {p.items.length === 0 && editing !== 'new' && (
                <p className="text-sm text-slate-500">
                  No medicines yet.{isAuthorDoctor && p.hasImage && p.ocrStatus === 'NOT_REQUESTED' ? ' Run OCR or add them manually.' : ''}
                </p>
              )}
              {canEdit && p.pendingReviewCount > 0 && (
                <p className="text-sm font-semibold text-warning-600">
                  {p.pendingReviewCount} low-confidence line{p.pendingReviewCount === 1 ? '' : 's'} must be checked against the image before verifying.
                </p>
              )}
              <ul className="space-y-3">
                {p.items.map((i) => {
                  const needsReview = i.confidenceFlagged && !i.reviewed
                  return (
                    <li key={i.id} data-testid={`item-${i.id}`}
                      className={`rounded-xl border p-3 ${i.excluded ? 'opacity-60 border-slate-200 bg-slate-50'
                        : needsReview ? 'border-warning-500/60 bg-warning-50' : 'border-slate-200'}`}>
                      {editing === i.id ? (
                        <ItemEditor initial={i} submitLabel="Save as reviewed" pending={saveItem.isPending}
                          onCancel={() => setEditing(null)}
                          onSubmit={(payload) => saveItem.mutate({ itemId: i.id, payload: { ...payload, excluded: false } })} />
                      ) : (
                        <div className="flex flex-col sm:flex-row sm:items-start gap-3">
                          <div className="flex-1 min-w-0">
                            <div className="flex flex-wrap items-center gap-2">
                              <span className={`font-semibold text-slate-900 ${i.excluded ? 'line-through' : ''}`}>{i.medicineName}</span>
                              {i.genericName && <span className="text-xs text-slate-500">({i.genericName})</span>}
                              {i.source === 'OCR' && i.confidence != null && (
                                <span className={`text-[10px] font-bold px-1.5 py-0.5 rounded ${i.confidenceFlagged ? 'bg-warning-500/20 text-warning-600' : 'bg-slate-100 text-slate-500'}`}>
                                  OCR {Number(i.confidence).toFixed(0)}%
                                </span>
                              )}
                              {i.source === 'MANUAL' && <span className="text-[10px] font-bold px-1.5 py-0.5 rounded bg-slate-100 text-slate-500">Typed by doctor</span>}
                              {needsReview && <span className="text-[10px] font-bold uppercase text-warning-600">Needs review</span>}
                              {i.excluded && <span className="text-[10px] font-bold uppercase text-slate-500">Excluded</span>}
                            </div>
                            <p className="text-sm text-slate-600 mt-0.5">
                              {[i.dosage, i.frequency, i.duration].filter(Boolean).join(' · ') || '—'}
                              {i.instructions ? ` · ${i.instructions}` : ''}
                            </p>
                            {i.reviewed && i.reviewedByName && (
                              <p className="text-[11px] text-slate-400 mt-0.5">Reviewed by {i.reviewedByName}{i.reviewedAt ? ` on ${formatDateTime(i.reviewedAt)}` : ''}</p>
                            )}
                            {isAuthorDoctor && i.source === 'OCR' && i.extractedText && i.reviewed && (
                              <p className="text-[11px] text-slate-400 mt-0.5">Originally read: {i.extractedText}</p>
                            )}
                          </div>
                          {user?.role === 'PATIENT' && p.verificationStatus === 'VERIFIED' && !i.excluded && (
                            <Link
                              to={`/reminders?itemId=${i.id}&name=${encodeURIComponent(i.medicineName)}${i.dosage ? `&dosage=${encodeURIComponent(i.dosage)}` : ''}`}
                              className="shrink-0 self-start px-2.5 py-1 text-xs font-semibold text-primary-700 bg-primary-50 hover:bg-primary-100 rounded-lg border border-primary-200">
                              Remind me
                            </Link>
                          )}
                          {canEdit && editing === null && (
                            <div className="flex gap-1.5 shrink-0">
                              {needsReview && (
                                <button type="button" disabled={saveItem.isPending}
                                  onClick={() => saveItem.mutate({ itemId: i.id, payload: {
                                    medicineName: i.medicineName, dosage: i.dosage ?? undefined, frequency: i.frequency ?? undefined,
                                    duration: i.duration ?? undefined, instructions: i.instructions ?? undefined, excluded: false } })}
                                  className="px-2.5 py-1 text-xs font-semibold text-success-600 bg-success-50 hover:bg-success-500 hover:text-white rounded-lg border border-success-500/30">
                                  Looks correct
                                </button>
                              )}
                              <button type="button" onClick={() => setEditing(i.id)}
                                className="px-2.5 py-1 text-xs font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg">
                                Correct
                              </button>
                              <button type="button" disabled={saveItem.isPending}
                                onClick={() => saveItem.mutate({ itemId: i.id, payload: {
                                  medicineName: i.medicineName, dosage: i.dosage ?? undefined, frequency: i.frequency ?? undefined,
                                  duration: i.duration ?? undefined, instructions: i.instructions ?? undefined, excluded: !i.excluded } })}
                                className="px-2.5 py-1 text-xs font-semibold text-slate-500 hover:text-danger-600 rounded-lg">
                                {i.excluded ? 'Include' : 'Exclude'}
                              </button>
                            </div>
                          )}
                        </div>
                      )}
                    </li>
                  )
                })}
                {editing === 'new' && (
                  <li className="rounded-xl border border-primary-200 p-3">
                    <ItemEditor submitLabel="Add medicine" pending={saveItem.isPending}
                      onCancel={() => setEditing(null)}
                      onSubmit={(payload) => saveItem.mutate({ itemId: 'new', payload })} />
                  </li>
                )}
              </ul>
            </>
          )}

          {canEdit && editing === null && (
            <div className="border-t border-slate-100 pt-4 space-y-3">
              <h3 className="text-sm font-bold text-slate-900">Doctor decision</h3>
              <button type="button"
                disabled={decide.isPending || p.pendingReviewCount > 0 || included === 0 || p.ocrStatus === 'PROCESSING'}
                onClick={() => {
                  if (window.confirm('Verify this prescription? It will be locked and shown to the patient.')) {
                    decide.mutate({ status: 'VERIFIED' })
                  }
                }}
                className="w-full sm:w-auto px-4 py-2 text-sm font-semibold text-white bg-success-600 hover:bg-success-500 disabled:opacity-50 rounded-lg shadow-sm">
                Verify prescription
              </button>
              {(p.pendingReviewCount > 0 || included === 0) && (
                <p className="text-xs text-slate-500">
                  {included === 0 ? 'Add at least one medicine first.' : 'Review the highlighted lines first.'}
                </p>
              )}
              <div className="flex flex-col sm:flex-row gap-2">
                <input aria-label="Reason for flagging" value={flagNotes} onChange={(e) => setFlagNotes(e.target.value)} maxLength={2000}
                  placeholder="Reason for flagging (e.g. image unreadable)" className={INPUT} />
                <button type="button" disabled={decide.isPending || !flagNotes.trim()}
                  onClick={() => decide.mutate({ status: 'FLAGGED', notes: flagNotes })}
                  className="px-4 py-1.5 text-sm font-semibold text-danger-600 bg-danger-50 hover:bg-danger-500 hover:text-white disabled:opacity-50 rounded-lg border border-danger-500/30 whitespace-nowrap">
                  Flag
                </button>
              </div>
            </div>
          )}
        </section>
      </div>
    </div>
  )
}
