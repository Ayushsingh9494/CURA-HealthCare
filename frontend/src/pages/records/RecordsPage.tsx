import { Link, useSearchParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { fetchRecords } from '../../api/records'
import { useAuthStore } from '../../store/authStore'
import { apiErrorMessage, formatDateTime } from '../../lib/format'

export default function RecordsPage() {
  const { user } = useAuthStore()
  const isDoctor = user?.role === 'DOCTOR'
  const [params] = useSearchParams()
  const patientId = isDoctor && params.get('patientId') ? Number(params.get('patientId')) : undefined

  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['records', patientId ?? 'mine'],
    queryFn: () => fetchRecords(patientId),
  })

  const heading = patientId
    ? `Patient history${data?.[0]?.patientName ? ` — ${data[0].patientName}` : ''}`
    : isDoctor
      ? 'Records I wrote'
      : 'My medical records'

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight">{heading}</h1>
          <p className="text-sm text-slate-500 mt-1">
            {patientId
              ? 'Your own records for this patient plus their non-confidential records from other doctors.'
              : isDoctor
                ? 'To write a new record, open a confirmed or completed appointment in your schedule.'
                : 'Records written by your doctors. You can attach lab reports and scans to them.'}
          </p>
        </div>
        {patientId && (
          <Link to="/records" className="self-start text-sm font-semibold text-primary-600 hover:text-primary-700">
            ← Records I wrote
          </Link>
        )}
      </div>

      <div className="rounded-xl bg-warning-50 border border-warning-500/30 p-3 text-xs text-warning-600">
        Educational prototype with synthetic data. Not a validated clinical record system.
      </div>

      {isLoading && <p className="text-sm text-slate-500">Loading records…</p>}
      {isError && (
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          Could not load records: {apiErrorMessage(error)}
        </div>
      )}
      {data && data.length === 0 && (
        <div className="rounded-2xl border border-dashed border-slate-300 p-10 text-center text-sm text-slate-500">
          No records yet.
        </div>
      )}

      <ul className="space-y-3">
        {data?.map((r) => (
          <li key={r.id}>
            <Link
              to={`/records/${r.id}`}
              className="block bg-white rounded-2xl border border-slate-200 p-5 shadow-sm hover:border-primary-300 hover:shadow transition"
            >
              <div className="flex flex-wrap items-center gap-2">
                <h3 className="font-bold text-slate-900">{r.title}</h3>
                {r.confidential && (
                  <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full border bg-danger-50 text-danger-600 border-danger-500/30">
                    Confidential
                  </span>
                )}
                {r.attachmentCount > 0 && (
                  <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full border bg-slate-50 text-slate-600 border-slate-200">
                    {r.attachmentCount} file{r.attachmentCount === 1 ? '' : 's'}
                  </span>
                )}
              </div>
              <p className="text-sm text-slate-600 mt-1">
                {isDoctor && !patientId ? r.patientName ?? `Patient #${r.patientId}` : r.doctorName}
                {r.specialization ? ` · ${r.specialization}` : ''}
              </p>
              {r.diagnosis && <p className="text-xs text-slate-500 mt-1 line-clamp-1">Diagnosis: {r.diagnosis}</p>}
              <p className="text-[11px] text-slate-400 mt-1">Written {formatDateTime(r.createdAt)}</p>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  )
}
