import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery } from '@tanstack/react-query'
import { answerTriage, fetchComplaints, startTriage, type TriageSession } from '../../api/triage'
import { apiErrorMessage } from '../../lib/format'

const INPUT =
  'w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary-500'
const MAX_QUESTIONS = 25

const RESULT_STYLE: Record<string, { box: string; badge: string }> = {
  EMERGENCY: { box: 'bg-danger-50 border-danger-500/40', badge: 'bg-danger-500 text-white' },
  URGENT: { box: 'bg-warning-50 border-warning-500/40', badge: 'bg-warning-500 text-white' },
  SEE_DOCTOR: { box: 'bg-primary-50 border-primary-200', badge: 'bg-primary-600 text-white' },
}

export default function TriagePage() {
  const [age, setAge] = useState('')
  const [sex, setSex] = useState<'F' | 'M' | ''>('')
  const [complaint, setComplaint] = useState('')
  const [filter, setFilter] = useState('')
  const [session, setSession] = useState<TriageSession | null>(null)

  const complaints = useQuery({ queryKey: ['triage', 'complaints'], queryFn: fetchComplaints })
  const shown = useMemo(
    () => (complaints.data ?? []).filter((c) => c.text.toLowerCase().includes(filter.trim().toLowerCase())),
    [complaints.data, filter],
  )

  const start = useMutation({
    mutationFn: () => startTriage(Number(age), sex as 'F' | 'M', complaint),
    onSuccess: setSession,
  })
  const answer = useMutation({
    mutationFn: (yes: boolean) => answerTriage(session!.id, session!.question!.code, yes),
    onSuccess: setSession,
  })

  const restart = () => {
    setSession(null)
    setComplaint('')
    start.reset()
    answer.reset()
  }

  const result = session?.result
  const question = session?.question

  return (
    <div className="max-w-2xl mx-auto px-4 sm:px-6 py-8 space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900 tracking-tight">Symptom check</h1>
        <p className="text-sm text-slate-500 mt-1">
          Answer a few yes/no questions and get guidance on how urgently to seek care.
        </p>
      </div>

      <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">
        <strong>In an emergency, do not use this tool.</strong> Call your local emergency number (112 in India) now if
        you have severe chest pain, trouble breathing, fainting, or signs of a stroke.
      </div>

      {!session && (
        <form
          className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm space-y-5"
          onSubmit={(e) => {
            e.preventDefault()
            start.mutate()
          }}
        >
          <div className="grid grid-cols-2 gap-4">
            <label className="text-xs font-semibold text-slate-600 space-y-1">
              <span>Age</span>
              <input id="tri-age" type="number" min={0} max={120} required value={age}
                onChange={(e) => setAge(e.target.value)} className={INPUT} />
            </label>
            <fieldset className="text-xs font-semibold text-slate-600 space-y-1">
              <legend>Sex</legend>
              <div className="flex gap-2 pt-1">
                {(['F', 'M'] as const).map((s) => (
                  <button key={s} type="button" aria-pressed={sex === s} onClick={() => setSex(s)}
                    className={`flex-1 py-2 text-sm font-semibold rounded-lg border ${sex === s
                      ? 'bg-primary-600 text-white border-primary-600' : 'bg-white text-slate-600 border-slate-300 hover:bg-slate-50'}`}>
                    {s === 'F' ? 'Female' : 'Male'}
                  </button>
                ))}
              </div>
            </fieldset>
          </div>
          <p className="text-[11px] text-slate-400 -mt-3">
            The model was trained on data recording only female and male, so these are the two options.
          </p>

          <div>
            <label htmlFor="tri-filter" className="block text-xs font-semibold text-slate-600 mb-1">
              What is your main problem?
            </label>
            <input id="tri-filter" value={filter} onChange={(e) => setFilter(e.target.value)} className={INPUT}
              placeholder="Search, e.g. cough, fever, pain" />
            <div className="mt-2 max-h-64 overflow-y-auto rounded-lg border border-slate-200 divide-y divide-slate-100"
              role="radiogroup" aria-label="Main problem">
              {complaints.isLoading && <p className="p-3 text-sm text-slate-500">Loading…</p>}
              {shown.map((c) => (
                <button key={c.code} type="button" role="radio" aria-checked={complaint === c.code}
                  onClick={() => setComplaint(c.code)}
                  className={`w-full text-left px-3 py-2 text-sm ${complaint === c.code
                    ? 'bg-primary-50 text-primary-800 font-semibold' : 'text-slate-700 hover:bg-slate-50'}`}>
                  {c.text}
                </button>
              ))}
              {complaints.data && shown.length === 0 && <p className="p-3 text-sm text-slate-500">No match.</p>}
            </div>
          </div>

          {start.isError && (
            <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">
              {apiErrorMessage(start.error, 'Could not start')}
            </div>
          )}
          <button type="submit" disabled={!age || !sex || !complaint || start.isPending}
            className="w-full px-4 py-2.5 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 disabled:opacity-50 rounded-lg shadow-sm">
            {start.isPending ? 'Starting…' : 'Start'}
          </button>
        </form>
      )}

      {question && (
        <section className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm space-y-5" aria-live="polite">
          <div className="flex items-center justify-between text-xs text-slate-500">
            <span>Question {question.number}{question.screening ? ' · safety check' : ''}</span>
            <span>up to {MAX_QUESTIONS}</span>
          </div>
          <div className="h-1.5 rounded-full bg-slate-100 overflow-hidden">
            <div className="h-full bg-primary-500 transition-all"
              style={{ width: `${Math.min(100, (question.number / MAX_QUESTIONS) * 100)}%` }} />
          </div>
          <p className="text-lg font-semibold text-slate-900" data-testid="triage-question">{question.text}</p>
          {answer.isError && (
            <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">
              {apiErrorMessage(answer.error, 'Could not save the answer')}
            </div>
          )}
          <div className="grid grid-cols-2 gap-3">
            <button type="button" disabled={answer.isPending} onClick={() => answer.mutate(true)}
              className="py-3 text-base font-semibold text-white bg-primary-600 hover:bg-primary-700 disabled:opacity-50 rounded-xl shadow-sm">
              Yes
            </button>
            <button type="button" disabled={answer.isPending} onClick={() => answer.mutate(false)}
              className="py-3 text-base font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 disabled:opacity-50 rounded-xl">
              No
            </button>
          </div>
          <button type="button" onClick={restart} className="text-xs font-semibold text-slate-500 hover:text-slate-700">
            Start over
          </button>
        </section>
      )}

      {result && (
        <section className={`rounded-2xl border p-6 shadow-sm space-y-4 ${RESULT_STYLE[result.urgency].box}`}
          data-testid="triage-result" aria-live="polite">
          <span className={`inline-block text-[11px] font-bold uppercase tracking-wider px-2.5 py-1 rounded-full ${RESULT_STYLE[result.urgency].badge}`}>
            {result.urgency.replace('_', ' ')}
          </span>
          <h2 className="text-2xl font-bold text-slate-900">{result.headline}</h2>
          {result.redFlag && <p className="text-sm font-semibold text-danger-700">{result.redFlag}</p>}
          <p className="text-sm text-slate-700">{result.advice}</p>
          {result.urgency !== 'EMERGENCY' && (
            <Link to={`/doctors?specialization=${encodeURIComponent(result.specialty)}`}
              className="inline-block px-4 py-2 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 rounded-lg shadow-sm">
              Find a {result.specialty} doctor
            </Link>
          )}
          <p className="text-xs text-slate-600 border-t border-slate-200 pt-3">
            <strong>{result.disclaimer}</strong> Educational prototype trained on synthetic data
            ({result.modelVersion}); it can be wrong. If you feel worse, seek care.
          </p>
          <button type="button" onClick={restart} className="text-sm font-semibold text-primary-700 hover:text-primary-800">
            Check other symptoms
          </button>
        </section>
      )}
    </div>
  )
}
