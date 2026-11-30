import { Link, useLocation } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { cancelAppointment, fetchMyAppointments, updateAppointmentStatus } from '../../api/appointments'
import { useAuthStore } from '../../store/authStore'
import type { Appointment, DoctorSettableStatus } from '../../types/appointment'
import { apiErrorMessage, formatDateTime, formatTime } from '../../lib/format'
import { SlotTypeBadge, StatusBadge } from '../../components/appointments/StatusBadge'

function isCancellable(a: Appointment) {
  return a.status === 'PENDING' || a.status === 'CONFIRMED'
}

const BTN = 'px-3.5 py-1.5 text-xs font-semibold rounded-lg transition-colors disabled:opacity-60'

export default function MyAppointmentsPage() {
  const { user } = useAuthStore()
  const isDoctor = user?.role === 'DOCTOR'
  const location = useLocation()
  const justBooked = (location.state as { justBooked?: boolean } | null)?.justBooked
  const queryClient = useQueryClient()

  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['appointments'],
    queryFn: fetchMyAppointments,
  })

  const cancel = useMutation({
    mutationFn: (id: number) => cancelAppointment(id),
    onSuccess: (appt) => {
      queryClient.invalidateQueries({ queryKey: ['appointments'] })
      queryClient.invalidateQueries({ queryKey: ['slots', appt.doctorId] })
      queryClient.invalidateQueries({ queryKey: ['my-slots'] })
    },
  })

  const setStatus = useMutation({
    mutationFn: ({ id, status, doctorNotes }: { id: number; status: DoctorSettableStatus; doctorNotes?: string }) =>
      updateAppointmentStatus(id, { status, doctorNotes }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['appointments'] }),
  })

  const changeStatus = (a: Appointment, status: DoctorSettableStatus) => {
    let doctorNotes: string | undefined
    if (status === 'COMPLETED') {
      const notes = window.prompt('Consultation notes (optional, synthetic data only):', a.doctorNotes ?? '')
      if (notes === null) return
      doctorNotes = notes.trim() || undefined
    } else if (status === 'NO_SHOW' && !window.confirm('Mark this appointment as a no-show?')) {
      return
    }
    setStatus.mutate({ id: a.id, status, doctorNotes })
  }

  const now = Date.now()
  const upcoming = (data ?? []).filter((a) => new Date(a.endTime).getTime() >= now && a.status !== 'CANCELLED')
  const other = (data ?? []).filter((a) => !upcoming.includes(a))

  const renderRow = (a: Appointment) => {
    const started = new Date(a.startTime).getTime() <= now
    const ended = new Date(a.endTime).getTime() <= now
    const busy = setStatus.isPending && setStatus.variables?.id === a.id

    return (
      <li key={a.id} className="bg-white rounded-2xl border border-slate-200 p-5 shadow-sm flex flex-col sm:flex-row sm:items-center gap-4">
        <div className="flex-1 min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <h3 className="font-bold text-slate-900">
              {isDoctor ? a.patientName ?? `Patient #${a.patientId}` : a.doctorName}
            </h3>
            <StatusBadge status={a.status} />
            <SlotTypeBadge type={a.appointmentType} />
          </div>
          <p className="text-sm text-slate-600 mt-1">
            {formatDateTime(a.startTime)} – {formatTime(a.endTime)}
          </p>
          {!isDoctor && (
            <p className="text-xs text-slate-500 mt-0.5">
              {a.specialization}
              {a.hospitalName && a.appointmentType === 'IN_PERSON' ? ` · ${a.hospitalName}` : ''}
            </p>
          )}
          {a.reason && <p className="text-xs text-slate-500 mt-1">Reason: {a.reason}</p>}
          {isDoctor && a.patientNotes && <p className="text-xs text-slate-500 mt-0.5">Patient notes: {a.patientNotes}</p>}
          {a.doctorNotes && <p className="text-xs text-slate-600 mt-0.5">Doctor notes: {a.doctorNotes}</p>}
          {a.videoRoomId && a.status !== 'CANCELLED' && (
            <p className="text-[11px] text-slate-400 mt-1">Video room (simulated): {a.videoRoomId}</p>
          )}
        </div>

        <div className="flex flex-wrap gap-2 self-start sm:self-center">
          {isDoctor && (a.status === 'CONFIRMED' || a.status === 'COMPLETED') && (
            <Link
              to={`/records/new?appointmentId=${a.id}`}
              className={`${BTN} text-primary-700 bg-primary-50 hover:bg-primary-100 border border-primary-200`}
            >
              Write record
            </Link>
          )}
          {isDoctor && a.status === 'PENDING' && !ended && (
            <button
              type="button"
              disabled={busy}
              onClick={() => changeStatus(a, 'CONFIRMED')}
              className={`${BTN} text-white bg-success-600 hover:bg-success-500 shadow-sm`}
            >
              Confirm
            </button>
          )}
          {isDoctor && isCancellable(a) && started && (
            <>
              <button
                type="button"
                disabled={busy}
                onClick={() => changeStatus(a, 'COMPLETED')}
                className={`${BTN} text-white bg-primary-600 hover:bg-primary-700 shadow-sm`}
              >
                Mark completed
              </button>
              <button
                type="button"
                disabled={busy}
                onClick={() => changeStatus(a, 'NO_SHOW')}
                className={`${BTN} text-slate-700 bg-slate-100 hover:bg-slate-200 border border-slate-200`}
              >
                No-show
              </button>
            </>
          )}
          {isCancellable(a) && !started && (
            <button
              type="button"
              disabled={cancel.isPending && cancel.variables === a.id}
              onClick={() => {
                if (window.confirm('Cancel this appointment? The slot will be released for other patients.')) {
                  cancel.mutate(a.id)
                }
              }}
              className={`${BTN} text-danger-600 bg-danger-50 hover:bg-danger-500 hover:text-white border border-danger-500/30`}
            >
              {cancel.isPending && cancel.variables === a.id ? 'Cancelling…' : 'Cancel'}
            </button>
          )}
        </div>
      </li>
    )
  }

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight">
            {isDoctor ? 'My schedule' : 'My appointments'}
          </h1>
          <p className="text-sm text-slate-500 mt-1">
            {isDoctor
              ? 'Confirm new bookings, then mark them completed or no-show once they start.'
              : 'Your booked consultations.'}
          </p>
        </div>
        <Link
          to={isDoctor ? '/availability' : '/doctors'}
          className="self-start px-4 py-2 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 rounded-lg shadow-sm"
        >
          {isDoctor ? 'Manage availability' : 'Book a new appointment'}
        </Link>
      </div>

      {justBooked && (
        <div className="rounded-xl bg-success-50 border border-success-500/30 p-4 text-sm text-success-600 font-medium">
          Appointment booked. It is pending confirmation by the doctor.
        </div>
      )}

      {setStatus.isError && (
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          {apiErrorMessage(setStatus.error, 'Could not update appointment')}
        </div>
      )}

      {cancel.isError && (
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          {apiErrorMessage(cancel.error, 'Could not cancel appointment')}
        </div>
      )}

      {isLoading && <p className="text-sm text-slate-500">Loading appointments…</p>}
      {isError && (
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          Could not load appointments: {apiErrorMessage(error)}
        </div>
      )}

      {data && data.length === 0 && (
        <div className="rounded-2xl border border-dashed border-slate-300 p-10 text-center text-sm text-slate-500">
          No appointments yet.
        </div>
      )}

      {upcoming.length > 0 && (
        <section className="space-y-3">
          <h2 className="text-xs font-semibold uppercase tracking-wide text-slate-500">Upcoming</h2>
          <ul className="space-y-3">{upcoming.map(renderRow)}</ul>
        </section>
      )}

      {other.length > 0 && (
        <section className="space-y-3">
          <h2 className="text-xs font-semibold uppercase tracking-wide text-slate-500">Past &amp; cancelled</h2>
          <ul className="space-y-3 opacity-80">{other.map(renderRow)}</ul>
        </section>
      )}
    </div>
  )
}
