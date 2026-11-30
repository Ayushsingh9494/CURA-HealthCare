import { useNavigate, useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { createRecord } from '../../api/records'
import { fetchMyAppointments } from '../../api/appointments'
import RecordForm from '../../components/records/RecordForm'
import { apiErrorMessage, formatDateTime } from '../../lib/format'

export default function NewRecordPage() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [params] = useSearchParams()
  const appointmentId = Number(params.get('appointmentId'))

  // The schedule is already cached when coming from it; used only to show context.
  const { data: appointments } = useQuery({ queryKey: ['appointments'], queryFn: fetchMyAppointments })
  const appointment = appointments?.find((a) => a.id === appointmentId)

  const create = useMutation({
    mutationFn: createRecord,
    onSuccess: (record) => {
      queryClient.invalidateQueries({ queryKey: ['records'] })
      navigate(`/records/${record.id}`, { replace: true })
    },
  })

  if (!appointmentId) {
    return (
      <div className="max-w-3xl mx-auto px-4 py-8 text-sm text-slate-600">
        Open a confirmed or completed appointment in your schedule to write a record.
      </div>
    )
  }

  return (
    <div className="max-w-3xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900 tracking-tight">New medical record</h1>
        {appointment && (
          <p className="text-sm text-slate-500 mt-1">
            {appointment.patientName ?? `Patient #${appointment.patientId}`} · appointment on{' '}
            {formatDateTime(appointment.startTime)}
          </p>
        )}
      </div>
      <div className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm">
        <RecordForm
          submitLabel="Create record"
          pending={create.isPending}
          error={create.isError ? apiErrorMessage(create.error, 'Could not create record') : null}
          onCancel={() => navigate('/appointments')}
          onSubmit={(fields) => create.mutate({ ...fields, appointmentId })}
        />
      </div>
    </div>
  )
}
