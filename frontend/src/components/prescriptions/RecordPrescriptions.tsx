import { useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { createPrescription, fetchPrescriptions } from '../../api/prescriptions'
import { apiErrorMessage, formatDateTime } from '../../lib/format'
import { OcrBadge, VerificationBadge } from './PrescriptionBadges'

const MAX_BYTES = 10 * 1024 * 1024

/** Prescriptions section on a record page; the record's doctor can add one with an optional image. */
export default function RecordPrescriptions({ recordId, canCreate }: { recordId: number; canCreate: boolean }) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const [notes, setNotes] = useState('')
  const [image, setImage] = useState<File | null>(null)
  const [fileError, setFileError] = useState<string | null>(null)
  const fileInput = useRef<HTMLInputElement>(null)

  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['prescriptions', 'record', recordId],
    queryFn: () => fetchPrescriptions(recordId),
  })

  const create = useMutation({
    mutationFn: () => createPrescription(recordId, notes, image),
    onSuccess: (p) => {
      queryClient.invalidateQueries({ queryKey: ['prescriptions'] })
      navigate(`/prescriptions/${p.id}`)
    },
  })

  return (
    <section className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm space-y-4">
      <div className="flex items-center justify-between gap-3">
        <h2 className="font-bold text-slate-900">Prescriptions</h2>
        {canCreate && !open && (
          <button type="button" onClick={() => setOpen(true)}
            className="px-3.5 py-1.5 text-xs font-semibold text-white bg-primary-600 hover:bg-primary-700 rounded-lg shadow-sm">
            New prescription
          </button>
        )}
      </div>

      {open && (
        <form
          className="rounded-xl border border-primary-200 bg-primary-50/40 p-4 space-y-3"
          onSubmit={(e) => {
            e.preventDefault()
            create.mutate()
          }}
        >
          <div>
            <label htmlFor="rx-image" className="block text-xs font-semibold text-slate-600 mb-1">
              Prescription image <span className="font-normal text-slate-400">(optional — PDF, PNG or JPEG, up to 10 MB)</span>
            </label>
            <input id="rx-image" ref={fileInput} type="file" accept="application/pdf,image/png,image/jpeg"
              onChange={(e) => {
                const f = e.target.files?.[0] ?? null
                setFileError(f && f.size > MAX_BYTES ? 'File is larger than 10 MB' : null)
                setImage(f && f.size <= MAX_BYTES ? f : null)
              }}
              className="text-sm text-slate-600 file:mr-3 file:px-3 file:py-1.5 file:rounded-lg file:border-0 file:bg-white file:text-slate-700 file:font-semibold" />
            <p className="text-xs text-slate-500 mt-1">
              The original is stored once and never replaced. Without an image you can type the medicines yourself.
            </p>
          </div>
          <div>
            <label htmlFor="rx-notes" className="block text-xs font-semibold text-slate-600 mb-1">
              Notes <span className="font-normal text-slate-400">(optional)</span>
            </label>
            <input id="rx-notes" maxLength={2000} value={notes} onChange={(e) => setNotes(e.target.value)}
              className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary-500" />
          </div>
          {(fileError || create.isError) && (
            <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">
              {fileError ?? apiErrorMessage(create.error, 'Could not create prescription')}
            </div>
          )}
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => { setOpen(false); setImage(null); setNotes('') }}
              className="px-4 py-2 text-sm font-semibold text-slate-700 bg-white hover:bg-slate-100 rounded-lg border border-slate-200">
              Cancel
            </button>
            <button type="submit" disabled={create.isPending || !!fileError}
              className="px-4 py-2 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 disabled:opacity-60 rounded-lg shadow-sm">
              {create.isPending ? 'Creating…' : 'Create prescription'}
            </button>
          </div>
        </form>
      )}

      {isLoading && <p className="text-sm text-slate-500">Loading prescriptions…</p>}
      {isError && <p className="text-sm text-danger-600">Could not load prescriptions: {apiErrorMessage(error)}</p>}
      {data?.length === 0 && <p className="text-sm text-slate-500">No prescriptions on this record.</p>}

      <ul className="divide-y divide-slate-100">
        {data?.map((p) => (
          <li key={p.id}>
            <Link to={`/prescriptions/${p.id}`} className="py-3 flex flex-wrap items-center gap-2 hover:bg-slate-50 -mx-2 px-2 rounded-lg">
              <span className="text-sm font-semibold text-slate-800">Prescription #{p.id}</span>
              <VerificationBadge status={p.verificationStatus} />
              {p.hasImage && <OcrBadge status={p.ocrStatus} />}
              <span className="text-xs text-slate-500">
                {p.itemCount} medicine{p.itemCount === 1 ? '' : 's'} · {formatDateTime(p.createdAt)}
              </span>
              {p.pendingReviewCount > 0 && !p.itemsHidden && (
                <span className="text-xs font-semibold text-warning-600">{p.pendingReviewCount} to review</span>
              )}
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
