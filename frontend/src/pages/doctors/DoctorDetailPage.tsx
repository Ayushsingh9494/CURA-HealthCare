import { useMemo, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { fetchDoctor, fetchDoctorSlots } from '../../api/doctors'
import { useAuthStore } from '../../store/authStore'
import type { Slot } from '../../types/appointment'
import { apiErrorMessage, formatDayKey, formatFee, formatTime } from '../../lib/format'
import BookingModal from '../../components/appointments/BookingModal'

/** Groups slots by calendar day (in the viewer's local time zone), preserving order. */
function groupByDay(slots: Slot[]): Array<[string, Slot[]]> {
  const groups = new Map<string, Slot[]>()
  for (const s of slots) {
    const key = formatDayKey(s.startTime)
    const list = groups.get(key) ?? []
    list.push(s)
    groups.set(key, list)
  }
  return Array.from(groups.entries())
}

export default function DoctorDetailPage() {
  const { id } = useParams()
  const doctorId = Number(id)
  const navigate = useNavigate()
  const { user } = useAuthStore()
  const canBook = user?.role === 'PATIENT'
  const [selected, setSelected] = useState<Slot | null>(null)

  const doctorQuery = useQuery({
    queryKey: ['doctor', doctorId],
    queryFn: () => fetchDoctor(doctorId),
    enabled: Number.isFinite(doctorId) && doctorId > 0,
  })

  const slotsQuery = useQuery({
    queryKey: ['slots', doctorId],
    queryFn: () => fetchDoctorSlots(doctorId),
    enabled: Number.isFinite(doctorId) && doctorId > 0,
  })

  const days = useMemo(() => groupByDay(slotsQuery.data ?? []), [slotsQuery.data])

  if (doctorQuery.isLoading) {
    return <p className="max-w-5xl mx-auto px-4 py-8 text-sm text-slate-500">Loading doctor…</p>
  }

  if (doctorQuery.isError || !doctorQuery.data) {
    return (
      <div className="max-w-5xl mx-auto px-4 py-8">
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          {apiErrorMessage(doctorQuery.error, 'Doctor not found')}
        </div>
        <Link to="/doctors" className="inline-block mt-4 text-sm font-semibold text-primary-600 hover:underline">
          ← Back to directory
        </Link>
      </div>
    )
  }

  const doctor = doctorQuery.data

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <Link to="/doctors" className="text-sm font-semibold text-primary-600 hover:underline">
        ← Back to directory
      </Link>

      {/* ── Profile ── */}
      <div className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm">
        <div className="flex flex-col sm:flex-row sm:items-start gap-5">
          <div className="w-16 h-16 shrink-0 rounded-2xl bg-primary-100 text-primary-700 text-xl font-bold flex items-center justify-center">
            {`${doctor.firstName?.[0] ?? ''}${doctor.lastName?.[0] ?? ''}` || 'Dr'}
          </div>
          <div className="flex-1 min-w-0">
            <h1 className="text-2xl font-bold text-slate-900 tracking-tight">{doctor.fullName}</h1>
            <p className="text-primary-600 font-semibold">{doctor.specialization}</p>
            <div className="flex flex-wrap gap-x-4 gap-y-1 mt-2 text-sm text-slate-600">
              {doctor.yearsOfExperience !== null && <span>{doctor.yearsOfExperience} years experience</span>}
              <span className="font-semibold text-slate-900">{formatFee(doctor.consultationFee)} per visit</span>
              <span>{doctor.acceptsVideoConsultation ? 'Offers video consultations' : 'In-person only'}</span>
            </div>
            {doctor.bio && <p className="text-sm text-slate-700 mt-4 leading-relaxed">{doctor.bio}</p>}
            <p className="text-[11px] text-slate-400 mt-3">Licence (synthetic): {doctor.medicalLicenseNo}</p>
          </div>
        </div>

        {doctor.hospital && (
          <div className="mt-6 rounded-xl bg-slate-50 border border-slate-200 p-4 text-sm">
            <p className="font-semibold text-slate-800">{doctor.hospital.name}</p>
            <p className="text-slate-500">{doctor.hospital.address}</p>
            {doctor.hospital.phone && <p className="text-slate-500 mt-1">{doctor.hospital.phone}</p>}
          </div>
        )}
      </div>

      {/* ── Slot picker ── */}
      <div className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm">
        <h2 className="text-base font-bold text-slate-900">Available slots</h2>
        {!canBook && (
          <p className="text-xs text-slate-500 mt-1">Only patient accounts can book appointments.</p>
        )}
        {!doctor.available && (
          <p className="text-sm text-warning-600 mt-2">This doctor is not currently accepting bookings.</p>
        )}

        {slotsQuery.isLoading && <p className="text-sm text-slate-500 mt-4">Loading slots…</p>}
        {slotsQuery.isError && (
          <p className="text-sm text-danger-600 mt-4">Could not load slots: {apiErrorMessage(slotsQuery.error)}</p>
        )}
        {slotsQuery.data && slotsQuery.data.length === 0 && (
          <p className="text-sm text-slate-500 mt-4">No open slots right now. Please check back later.</p>
        )}

        <div className="mt-4 space-y-4">
          {days.map(([day, slots]) => (
            <div key={day}>
              <p className="text-xs font-semibold uppercase tracking-wide text-slate-500 mb-2">{day}</p>
              <div className="flex flex-wrap gap-2">
                {slots.map((slot) => (
                  <button
                    key={slot.id}
                    type="button"
                    disabled={!canBook || !doctor.available}
                    onClick={() => setSelected(slot)}
                    className="px-3 py-1.5 rounded-lg border text-sm font-medium transition-colors border-slate-300 text-slate-700 hover:border-primary-500 hover:bg-primary-50 hover:text-primary-700 disabled:opacity-50 disabled:hover:bg-transparent disabled:hover:border-slate-300 disabled:hover:text-slate-700 disabled:cursor-not-allowed"
                    title={slot.slotType === 'VIDEO' ? 'Video consultation' : 'In-person visit'}
                  >
                    {formatTime(slot.startTime)}
                    {slot.slotType === 'VIDEO' && <span className="ml-1 text-primary-600 text-xs">● video</span>}
                  </button>
                ))}
              </div>
            </div>
          ))}
        </div>
      </div>

      {selected && (
        <BookingModal
          doctor={doctor}
          slot={selected}
          onClose={() => setSelected(null)}
          onBooked={() => {
            setSelected(null)
            navigate('/appointments', { state: { justBooked: true } })
          }}
        />
      )}
    </div>
  )
}
