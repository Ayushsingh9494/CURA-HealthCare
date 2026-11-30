import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { bookAppointment } from '../../api/appointments'
import type { Appointment, Slot } from '../../types/appointment'
import type { Doctor } from '../../types/doctor'
import { apiErrorMessage, formatDateTime, formatFee, formatTime } from '../../lib/format'
import { SlotTypeBadge } from './StatusBadge'

interface BookingModalProps {
  doctor: Doctor
  slot: Slot
  onClose: () => void
  onBooked: (appointment: Appointment) => void
}

function httpStatus(err: unknown): number | undefined {
  return (err as { response?: { status?: number } } | null)?.response?.status
}

export default function BookingModal({ doctor, slot, onClose, onBooked }: BookingModalProps) {
  const queryClient = useQueryClient()
  const [reason, setReason] = useState('')
  const [patientNotes, setPatientNotes] = useState('')

  const mutation = useMutation({
    mutationFn: () =>
      bookAppointment({
        slotId: slot.id,
        reason: reason.trim() || undefined,
        patientNotes: patientNotes.trim() || undefined,
      }),
    onSuccess: (appointment) => {
      queryClient.invalidateQueries({ queryKey: ['appointments'] })
      queryClient.invalidateQueries({ queryKey: ['slots', doctor.id] })
      onBooked(appointment)
    },
    onError: (err) => {
      // 409 = another patient took the slot first; refresh the picker so it disappears.
      if (httpStatus(err) === 409) {
        queryClient.invalidateQueries({ queryKey: ['slots', doctor.id] })
      }
    },
  })

  const conflict = httpStatus(mutation.error) === 409

  return (
    <div
      className="fixed inset-0 z-[60] flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="booking-title"
      onClick={(e) => {
        if (e.target === e.currentTarget && !mutation.isPending) onClose()
      }}
    >
      <div className="w-full max-w-md bg-white rounded-2xl shadow-2xl border border-slate-200 p-6">
        <h2 id="booking-title" className="text-lg font-bold text-slate-900">
          Confirm booking
        </h2>
        <p className="text-sm text-slate-500 mt-1">
          {doctor.fullName} · {doctor.specialization}
        </p>

        <div className="mt-4 rounded-xl bg-slate-50 border border-slate-200 p-4 space-y-2 text-sm">
          <div className="flex items-center justify-between">
            <span className="text-slate-500">When</span>
            <span className="font-semibold text-slate-800">
              {formatDateTime(slot.startTime)} – {formatTime(slot.endTime)}
            </span>
          </div>
          <div className="flex items-center justify-between">
            <span className="text-slate-500">Type</span>
            <SlotTypeBadge type={slot.slotType} />
          </div>
          <div className="flex items-center justify-between">
            <span className="text-slate-500">Fee</span>
            <span className="font-semibold text-slate-800">{formatFee(doctor.consultationFee)}</span>
          </div>
          {doctor.hospital && slot.slotType === 'IN_PERSON' && (
            <div className="flex items-start justify-between gap-4">
              <span className="text-slate-500">Where</span>
              <span className="text-right text-slate-700">{doctor.hospital.name}</span>
            </div>
          )}
        </div>

        <form
          className="mt-4 space-y-3"
          onSubmit={(e) => {
            e.preventDefault()
            mutation.mutate()
          }}
        >
          <div>
            <label htmlFor="reason" className="block text-xs font-semibold text-slate-600 mb-1">
              Reason for visit <span className="font-normal text-slate-400">(optional)</span>
            </label>
            <input
              id="reason"
              value={reason}
              maxLength={500}
              onChange={(e) => setReason(e.target.value)}
              className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary-500"
              placeholder="e.g. Follow-up for blood pressure"
            />
          </div>
          <div>
            <label htmlFor="notes" className="block text-xs font-semibold text-slate-600 mb-1">
              Notes for the doctor <span className="font-normal text-slate-400">(optional)</span>
            </label>
            <textarea
              id="notes"
              value={patientNotes}
              maxLength={2000}
              rows={3}
              onChange={(e) => setPatientNotes(e.target.value)}
              className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary-500"
            />
          </div>

          {mutation.isError && (
            <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">
              {conflict
                ? 'Sorry, another patient just booked this slot. Please pick another time.'
                : apiErrorMessage(mutation.error, 'Booking failed')}
            </div>
          )}

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={onClose}
              disabled={mutation.isPending}
              className="px-4 py-2 text-sm font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg"
            >
              {conflict ? 'Choose another slot' : 'Cancel'}
            </button>
            {!conflict && (
              <button
                type="submit"
                disabled={mutation.isPending}
                className="px-4 py-2 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 disabled:opacity-60 rounded-lg shadow-sm"
              >
                {mutation.isPending ? 'Booking…' : 'Confirm booking'}
              </button>
            )}
          </div>
        </form>
      </div>
    </div>
  )
}
