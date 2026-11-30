import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { createSlots, deleteSlot, fetchMySlots } from '../../api/appointments'
import type { Slot, SlotType } from '../../types/appointment'
import { apiErrorMessage, formatDayKey, formatTime } from '../../lib/format'
import { SlotTypeBadge } from '../../components/appointments/StatusBadge'

const DURATIONS = [15, 20, 30, 45, 60]

function toDateInput(d: Date) {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

const INPUT =
  'w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary-500'

export default function ManageAvailabilityPage() {
  const queryClient = useQueryClient()
  const tomorrow = useMemo(() => {
    const d = new Date()
    d.setDate(d.getDate() + 1)
    return toDateInput(d)
  }, [])

  const [date, setDate] = useState(tomorrow)
  const [time, setTime] = useState('10:00')
  const [duration, setDuration] = useState(30)
  const [count, setCount] = useState(4)
  const [slotType, setSlotType] = useState<SlotType>('IN_PERSON')
  const [created, setCreated] = useState<number | null>(null)

  const { data: slots, isLoading, isError, error } = useQuery({
    queryKey: ['my-slots'],
    queryFn: fetchMySlots,
  })

  const start = new Date(`${date}T${time}`)
  const validStart = !Number.isNaN(start.getTime())
  const end = validStart ? new Date(start.getTime() + duration * count * 60_000) : null

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['my-slots'] })
    queryClient.invalidateQueries({ queryKey: ['slots'] })
  }

  const create = useMutation({
    mutationFn: () =>
      createSlots({ startTime: start.toISOString(), durationMinutes: duration, count, slotType }),
    onSuccess: (newSlots) => {
      setCreated(newSlots.length)
      invalidate()
    },
    onMutate: () => setCreated(null),
  })

  const remove = useMutation({
    mutationFn: (id: number) => deleteSlot(id),
    onSuccess: invalidate,
  })

  const byDay = useMemo(() => {
    const groups = new Map<string, Slot[]>()
    for (const s of slots ?? []) {
      const key = formatDayKey(s.startTime)
      groups.set(key, [...(groups.get(key) ?? []), s])
    }
    return [...groups.entries()]
  }, [slots])

  const openCount = (slots ?? []).filter((s) => !s.booked).length

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight">My availability</h1>
          <p className="text-sm text-slate-500 mt-1">
            Publish time slots patients can book. Times are in your local time zone.
          </p>
        </div>
        <Link to="/appointments" className="self-start text-sm font-semibold text-primary-600 hover:text-primary-700">
          ← Back to schedule
        </Link>
      </div>

      <form
        className="bg-white rounded-2xl border border-slate-200 p-5 shadow-sm space-y-4"
        onSubmit={(e) => {
          e.preventDefault()
          if (validStart) create.mutate()
        }}
      >
        <h2 className="font-bold text-slate-900">Add slots</h2>
        <div className="grid grid-cols-2 md:grid-cols-5 gap-3">
          <label className="text-xs font-semibold text-slate-600 space-y-1">
            <span>Date</span>
            <input type="date" required min={toDateInput(new Date())} value={date}
              onChange={(e) => setDate(e.target.value)} className={INPUT} />
          </label>
          <label className="text-xs font-semibold text-slate-600 space-y-1">
            <span>First slot starts</span>
            <input type="time" required value={time} onChange={(e) => setTime(e.target.value)} className={INPUT} />
          </label>
          <label className="text-xs font-semibold text-slate-600 space-y-1">
            <span>Length</span>
            <select value={duration} onChange={(e) => setDuration(Number(e.target.value))} className={INPUT}>
              {DURATIONS.map((d) => (
                <option key={d} value={d}>{d} min</option>
              ))}
            </select>
          </label>
          <label className="text-xs font-semibold text-slate-600 space-y-1">
            <span>Number of slots</span>
            <input type="number" required min={1} max={16} value={count}
              onChange={(e) => setCount(Math.max(1, Math.min(16, Number(e.target.value) || 1)))} className={INPUT} />
          </label>
          <label className="text-xs font-semibold text-slate-600 space-y-1">
            <span>Type</span>
            <select value={slotType} onChange={(e) => setSlotType(e.target.value as SlotType)} className={INPUT}>
              <option value="IN_PERSON">In person</option>
              <option value="VIDEO">Video</option>
            </select>
          </label>
        </div>

        <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
          <p className="text-xs text-slate-500">
            {validStart && end
              ? `${count} × ${duration} min slots, ${formatDayKey(start.toISOString())} ${formatTime(start.toISOString())} – ${formatTime(end.toISOString())}`
              : 'Pick a date and time'}
          </p>
          <button
            type="submit"
            disabled={create.isPending || !validStart}
            className="px-4 py-2 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 disabled:opacity-60 rounded-lg shadow-sm"
          >
            {create.isPending ? 'Publishing…' : 'Publish slots'}
          </button>
        </div>

        {create.isError && (
          <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">
            {apiErrorMessage(create.error, 'Could not create slots')}
          </div>
        )}
        {created !== null && (
          <div className="rounded-lg bg-success-50 border border-success-500/30 p-3 text-sm text-success-600 font-medium">
            {created} slot{created === 1 ? '' : 's'} published.
          </div>
        )}
      </form>

      <section className="space-y-3">
        <div className="flex items-baseline justify-between">
          <h2 className="text-xs font-semibold uppercase tracking-wide text-slate-500">Upcoming slots</h2>
          {slots && (
            <span className="text-xs text-slate-500">
              {openCount} open · {slots.length - openCount} booked
            </span>
          )}
        </div>

        {remove.isError && (
          <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">
            {apiErrorMessage(remove.error, 'Could not remove slot')}
          </div>
        )}
        {isLoading && <p className="text-sm text-slate-500">Loading slots…</p>}
        {isError && (
          <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">
            Could not load slots: {apiErrorMessage(error)}
          </div>
        )}
        {slots && slots.length === 0 && (
          <div className="rounded-2xl border border-dashed border-slate-300 p-10 text-center text-sm text-slate-500">
            No upcoming slots. Patients cannot book you until you publish some.
          </div>
        )}

        {byDay.map(([day, daySlots]) => (
          <div key={day} className="bg-white rounded-2xl border border-slate-200 p-4 shadow-sm">
            <h3 className="text-sm font-bold text-slate-800 mb-3">{day}</h3>
            <ul className="flex flex-wrap gap-2">
              {daySlots.map((s) => (
                <li
                  key={s.id}
                  className={`flex items-center gap-2 rounded-lg border px-3 py-1.5 text-xs ${
                    s.booked ? 'bg-slate-50 border-slate-200 text-slate-500' : 'bg-white border-primary-200 text-slate-800'
                  }`}
                >
                  <span className="font-semibold">{formatTime(s.startTime)}–{formatTime(s.endTime)}</span>
                  <SlotTypeBadge type={s.slotType} />
                  {s.booked ? (
                    <span className="font-semibold text-slate-500">Booked</span>
                  ) : (
                    <button
                      type="button"
                      aria-label={`Remove slot at ${formatTime(s.startTime)}`}
                      disabled={remove.isPending && remove.variables === s.id}
                      onClick={() => remove.mutate(s.id)}
                      className="font-bold text-slate-400 hover:text-danger-600 disabled:opacity-50"
                    >
                      ✕
                    </button>
                  )}
                </li>
              ))}
            </ul>
          </div>
        ))}
      </section>
    </div>
  )
}
