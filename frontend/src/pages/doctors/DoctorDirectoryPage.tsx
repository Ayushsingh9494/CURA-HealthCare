import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { fetchDoctors } from '../../api/doctors'
import { SPECIALIZATIONS, type Doctor } from '../../types/doctor'
import { apiErrorMessage, formatFee } from '../../lib/format'

/** Delays updates to a value until it stops changing for `ms`. */
function useDebounced<T>(value: T, ms = 300): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value), ms)
    return () => clearTimeout(t)
  }, [value, ms])
  return debounced
}

function DoctorCard({ doctor }: { doctor: Doctor }) {
  const initials = `${doctor.firstName?.[0] ?? ''}${doctor.lastName?.[0] ?? ''}` || 'Dr'
  return (
    <Link
      to={`/doctors/${doctor.id}`}
      className="group bg-white rounded-2xl border border-slate-200 p-5 shadow-sm hover:shadow-md hover:border-primary-300 transition-all flex flex-col"
    >
      <div className="flex items-start gap-4">
        <div className="w-12 h-12 shrink-0 rounded-xl bg-primary-100 text-primary-700 font-bold flex items-center justify-center">
          {initials}
        </div>
        <div className="min-w-0">
          <h3 className="font-bold text-slate-900 group-hover:text-primary-700 truncate">{doctor.fullName}</h3>
          <p className="text-sm text-primary-600 font-medium">{doctor.specialization}</p>
          {doctor.yearsOfExperience !== null && (
            <p className="text-xs text-slate-500 mt-0.5">{doctor.yearsOfExperience} years experience</p>
          )}
        </div>
      </div>

      {doctor.hospital && (
        <p className="text-xs text-slate-600 mt-4 line-clamp-2">
          <span className="font-semibold">{doctor.hospital.name}</span>
          <br />
          <span className="text-slate-400">{doctor.hospital.address}</span>
        </p>
      )}

      <div className="mt-auto pt-4 flex items-center justify-between">
        <span className="font-bold text-slate-900">{formatFee(doctor.consultationFee)}</span>
        <div className="flex gap-1.5">
          {doctor.acceptsVideoConsultation && (
            <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full border bg-primary-50 text-primary-700 border-primary-200">
              Video
            </span>
          )}
          {!doctor.available && (
            <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full border bg-slate-100 text-slate-500 border-slate-300">
              Unavailable
            </span>
          )}
        </div>
      </div>
    </Link>
  )
}

export default function DoctorDirectoryPage() {
  const [name, setName] = useState('')
  const [params] = useSearchParams()
  const [specialization, setSpecialization] = useState(params.get('specialization') ?? '')
  const [videoOnly, setVideoOnly] = useState(false)
  const debouncedName = useDebounced(name.trim())

  const filters = {
    name: debouncedName || undefined,
    specialization: specialization || undefined,
    video: videoOnly ? true : undefined,
  }

  const { data: doctors, isLoading, isError, error } = useQuery({
    queryKey: ['doctors', filters],
    queryFn: () => fetchDoctors(filters),
  })

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900 tracking-tight">Find a doctor</h1>
        <p className="text-sm text-slate-500 mt-1">
          Search the CURA directory and book an in-person or video consultation.
        </p>
      </div>

      {/* ── Filters ── */}
      <div className="bg-white rounded-2xl border border-slate-200 p-4 shadow-sm flex flex-col md:flex-row gap-3 md:items-center">
        <input
          type="search"
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Search by doctor name…"
          aria-label="Search by doctor name"
          className="flex-1 rounded-lg border border-slate-300 px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary-500"
        />
        <select
          value={specialization}
          onChange={(e) => setSpecialization(e.target.value)}
          aria-label="Filter by specialization"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm bg-white focus:outline-none focus:ring-2 focus:ring-primary-500"
        >
          <option value="">All specializations</option>
          {SPECIALIZATIONS.map((s) => (
            <option key={s} value={s}>
              {s}
            </option>
          ))}
        </select>
        <label className="inline-flex items-center gap-2 text-sm text-slate-700 select-none">
          <input
            type="checkbox"
            checked={videoOnly}
            onChange={(e) => setVideoOnly(e.target.checked)}
            className="rounded border-slate-300 text-primary-600 focus:ring-primary-500"
          />
          Video consultation
        </label>
      </div>

      {/* ── Results ── */}
      {isLoading && <p className="text-sm text-slate-500">Loading doctors…</p>}

      {isError && (
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          Could not load doctors: {apiErrorMessage(error)}
        </div>
      )}

      {doctors && doctors.length === 0 && (
        <div className="rounded-2xl border border-dashed border-slate-300 p-10 text-center text-sm text-slate-500">
          No doctors match these filters.
        </div>
      )}

      {doctors && doctors.length > 0 && (
        <>
          <p className="text-xs text-slate-500">
            {doctors.length} doctor{doctors.length === 1 ? '' : 's'} found
          </p>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {doctors.map((d) => (
              <DoctorCard key={d.id} doctor={d} />
            ))}
          </div>
        </>
      )}

      <p className="text-[11px] text-slate-400">
        Educational prototype — all doctors, hospitals and licence numbers are synthetic.
      </p>
    </div>
  )
}
