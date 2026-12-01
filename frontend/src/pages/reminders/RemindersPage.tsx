import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { createReminder, deactivateReminder, fetchReminders, updateReminder } from '../../api/reminders'
import { DAYS, type DayOfWeek, type Reminder, type ReminderPayload } from '../../types/reminder'
import { apiErrorMessage, formatDateTime } from '../../lib/format'

const INPUT =
  'w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary-500'
const LABEL = 'block text-xs font-semibold text-slate-600 mb-1'
const BROWSER_ZONE = Intl.DateTimeFormat().resolvedOptions().timeZone || 'Asia/Kolkata'

function todayLocal() {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

function timeLabel(hhmmss: string) {
  const [h, m] = hhmmss.split(':').map(Number)
  const d = new Date()
  d.setHours(h, m, 0, 0)
  return d.toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })
}

function daysLabel(days: DayOfWeek[]) {
  if (days.length === 0 || days.length === 7) return 'Every day'
  return DAYS.filter((d) => days.includes(d.value)).map((d) => d.short).join(', ')
}

interface FormProps {
  initial?: Reminder
  linked?: { itemId: number; name: string; dosage: string | null }
  pending: boolean
  error: string | null
  onSubmit: (p: ReminderPayload) => void
  onCancel: () => void
}

function ReminderForm({ initial, linked, pending, error, onSubmit, onCancel }: FormProps) {
  const lockedName = !!linked || !!initial?.prescriptionItemId
  const [name, setName] = useState(initial?.medicineName ?? linked?.name ?? '')
  const [dosage, setDosage] = useState(initial?.dosage ?? linked?.dosage ?? '')
  const [instructions, setInstructions] = useState(initial?.instructions ?? '')
  const [time, setTime] = useState(initial?.reminderTime.slice(0, 5) ?? '08:00')
  const [days, setDays] = useState<DayOfWeek[]>(initial?.daysOfWeek ?? [])
  const [startDate, setStartDate] = useState(initial?.startDate ?? todayLocal())
  const [endDate, setEndDate] = useState(initial?.endDate ?? '')

  const toggle = (d: DayOfWeek) => setDays(days.includes(d) ? days.filter((x) => x !== d) : [...days, d])

  return (
    <form
      className="space-y-4"
      onSubmit={(e) => {
        e.preventDefault()
        onSubmit({
          prescriptionItemId: linked?.itemId,
          medicineName: lockedName ? undefined : name.trim(),
          dosage: lockedName ? undefined : dosage.trim() || undefined,
          instructions: instructions.trim() || undefined,
          reminderTime: time,
          daysOfWeek: days,
          timezone: initial?.timezone ?? BROWSER_ZONE,
          startDate,
          endDate: endDate || null,
        })
      }}
    >
      <div className="grid sm:grid-cols-2 gap-4">
        <div>
          <label htmlFor="rem-name" className={LABEL}>Medicine</label>
          <input id="rem-name" required={!lockedName} disabled={lockedName} maxLength={255} value={name}
            onChange={(e) => setName(e.target.value)} className={`${INPUT} disabled:bg-slate-50 disabled:text-slate-600`} />
          {lockedName && <p className="text-xs text-slate-500 mt-1">From your verified prescription, so it can't be changed here.</p>}
        </div>
        <div>
          <label htmlFor="rem-dosage" className={LABEL}>Dosage <span className="font-normal text-slate-400">(optional)</span></label>
          <input id="rem-dosage" disabled={lockedName} maxLength={100} value={dosage}
            onChange={(e) => setDosage(e.target.value)} className={`${INPUT} disabled:bg-slate-50 disabled:text-slate-600`} />
        </div>
      </div>
      <div className="grid sm:grid-cols-3 gap-4">
        <div>
          <label htmlFor="rem-time" className={LABEL}>Time</label>
          <input id="rem-time" type="time" required value={time} onChange={(e) => setTime(e.target.value)} className={INPUT} />
        </div>
        <div>
          <label htmlFor="rem-start" className={LABEL}>Start date</label>
          <input id="rem-start" type="date" required value={startDate} onChange={(e) => setStartDate(e.target.value)} className={INPUT} />
        </div>
        <div>
          <label htmlFor="rem-end" className={LABEL}>End date <span className="font-normal text-slate-400">(optional)</span></label>
          <input id="rem-end" type="date" min={startDate} value={endDate} onChange={(e) => setEndDate(e.target.value)} className={INPUT} />
        </div>
      </div>
      <div>
        <span className={LABEL}>Days <span className="font-normal text-slate-400">(none selected = every day)</span></span>
        <div className="flex flex-wrap gap-2" role="group" aria-label="Days of the week">
          {DAYS.map((d) => (
            <button key={d.value} type="button" aria-pressed={days.includes(d.value)} onClick={() => toggle(d.value)}
              className={`px-3 py-1.5 text-xs font-semibold rounded-lg border ${days.includes(d.value)
                ? 'bg-primary-600 text-white border-primary-600' : 'bg-white text-slate-600 border-slate-300 hover:bg-slate-50'}`}>
              {d.short}
            </button>
          ))}
        </div>
      </div>
      <div>
        <label htmlFor="rem-notes" className={LABEL}>Instructions <span className="font-normal text-slate-400">(optional)</span></label>
        <input id="rem-notes" maxLength={500} value={instructions} onChange={(e) => setInstructions(e.target.value)}
          className={INPUT} placeholder="e.g. after food" />
      </div>
      <p className="text-xs text-slate-500">Times are in your time zone ({initial?.timezone ?? BROWSER_ZONE}). Reminders arrive in the bell at the top of the page.</p>
      {error && <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">{error}</div>}
      <div className="flex justify-end gap-2">
        <button type="button" onClick={onCancel} disabled={pending}
          className="px-4 py-2 text-sm font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg">Cancel</button>
        <button type="submit" disabled={pending}
          className="px-4 py-2 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 disabled:opacity-60 rounded-lg shadow-sm">
          {pending ? 'Saving…' : initial ? 'Save changes' : 'Create reminder'}
        </button>
      </div>
    </form>
  )
}

export default function RemindersPage() {
  const queryClient = useQueryClient()
  const [params, setParams] = useSearchParams()
  const itemId = Number(params.get('itemId')) || undefined
  const linked = itemId ? { itemId, name: params.get('name') ?? '', dosage: params.get('dosage') } : undefined
  const [mode, setMode] = useState<'new' | number | null>(linked ? 'new' : null)

  const { data, isLoading, isError, error } = useQuery({ queryKey: ['reminders'], queryFn: fetchReminders })

  const close = () => {
    setMode(null)
    if (linked) setParams({}, { replace: true })
  }
  const save = useMutation({
    mutationFn: (p: ReminderPayload) => (mode === 'new' ? createReminder(p) : updateReminder(mode as number, p)),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['reminders'] })
      close()
    },
  })
  const toggleActive = useMutation({
    mutationFn: (r: Reminder) =>
      r.active
        ? deactivateReminder(r.id)
        : updateReminder(r.id, {
            reminderTime: r.reminderTime.slice(0, 5), medicineName: r.medicineName, dosage: r.dosage ?? undefined,
            instructions: r.instructions ?? undefined, daysOfWeek: r.daysOfWeek, timezone: r.timezone,
            startDate: r.startDate, endDate: r.endDate, active: true,
          }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['reminders'] }),
  })

  const editing = typeof mode === 'number' ? data?.find((r) => r.id === mode) : undefined

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight">Medication reminders</h1>
          <p className="text-sm text-slate-500 mt-1">Get a reminder in CURA at the times you take your medicines.</p>
        </div>
        {mode === null && (
          <button type="button" onClick={() => setMode('new')}
            className="self-start px-4 py-2 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 rounded-lg shadow-sm">
            New reminder
          </button>
        )}
      </div>

      <div className="rounded-xl bg-warning-50 border border-warning-500/30 p-3 text-xs text-warning-600">
        Educational prototype: reminders are delivered inside CURA only (simulated notifications), not by SMS or email.
      </div>

      {mode !== null && (mode === 'new' || editing) && (
        <section className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm">
          <h2 className="font-bold text-slate-900 mb-4">{mode === 'new' ? 'New reminder' : 'Edit reminder'}</h2>
          <ReminderForm key={String(mode)} initial={editing} linked={mode === 'new' ? linked : undefined}
            pending={save.isPending} error={save.isError ? apiErrorMessage(save.error, 'Could not save reminder') : null}
            onSubmit={(p) => save.mutate(p)} onCancel={close} />
        </section>
      )}

      {isLoading && <p className="text-sm text-slate-500">Loading reminders…</p>}
      {isError && (
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          Could not load reminders: {apiErrorMessage(error)}
        </div>
      )}
      {toggleActive.isError && (
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          {apiErrorMessage(toggleActive.error, 'Could not update reminder')}
        </div>
      )}
      {data?.length === 0 && mode === null && (
        <div className="rounded-2xl border border-dashed border-slate-300 p-10 text-center text-sm text-slate-500">
          No reminders yet. Create one, or use "Remind me" on a verified prescription.
        </div>
      )}

      <ul className="space-y-3">
        {data?.map((r) => (
          <li key={r.id} data-testid={`reminder-${r.id}`}
            className={`bg-white rounded-2xl border border-slate-200 p-5 shadow-sm flex flex-col sm:flex-row sm:items-center gap-4 ${r.active ? '' : 'opacity-60'}`}>
            <div className="text-2xl font-bold text-slate-900 tabular-nums w-28 shrink-0">{timeLabel(r.reminderTime)}</div>
            <div className="flex-1 min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                <h3 className="font-bold text-slate-900">{r.medicineName}</h3>
                {r.dosage && <span className="text-sm text-slate-600">{r.dosage}</span>}
                {r.prescriptionId && (
                  <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full border bg-primary-50 text-primary-700 border-primary-200">
                    From prescription
                  </span>
                )}
                {!r.active && (
                  <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full border bg-slate-100 text-slate-500 border-slate-300">Off</span>
                )}
              </div>
              <p className="text-xs text-slate-500 mt-1">
                {daysLabel(r.daysOfWeek)} · from {r.startDate}{r.endDate ? ` to ${r.endDate}` : ''}
                {r.instructions ? ` · ${r.instructions}` : ''}
              </p>
              <p className="text-xs text-slate-500 mt-0.5">
                {r.nextDueAt ? `Next: ${formatDateTime(r.nextDueAt)}` : r.active ? 'No more reminders in this date range' : 'Not active'}
                {r.lastSentAt ? ` · last sent ${formatDateTime(r.lastSentAt)}` : ''}
              </p>
            </div>
            {mode === null && (
              <div className="flex gap-2 self-start sm:self-center">
                <button type="button" onClick={() => setMode(r.id)}
                  className="px-3 py-1.5 text-xs font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg">Edit</button>
                <button type="button" disabled={toggleActive.isPending} onClick={() => toggleActive.mutate(r)}
                  className={`px-3 py-1.5 text-xs font-semibold rounded-lg border disabled:opacity-60 ${r.active
                    ? 'text-danger-600 bg-danger-50 hover:bg-danger-500 hover:text-white border-danger-500/30'
                    : 'text-success-600 bg-success-50 hover:bg-success-500 hover:text-white border-success-500/30'}`}>
                  {r.active ? 'Turn off' : 'Turn on'}
                </button>
              </div>
            )}
          </li>
        ))}
      </ul>
    </div>
  )
}
