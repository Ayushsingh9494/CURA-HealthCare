import { useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { downloadAttachment, fetchAttachments, fetchRecord, updateRecord, uploadAttachment } from '../../api/records'
import { useAuthStore } from '../../store/authStore'
import RecordForm from '../../components/records/RecordForm'
import RecordPrescriptions from '../../components/prescriptions/RecordPrescriptions'
import { ATTACHMENT_TYPE_LABELS, type AttachmentType, type RecordAttachment } from '../../types/record'
import { apiErrorMessage, formatDateTime } from '../../lib/format'

const MAX_BYTES = 10 * 1024 * 1024
const ACCEPT = 'application/pdf,image/png,image/jpeg'

function formatSize(bytes: number) {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

export default function RecordDetailPage() {
  const id = Number(useParams().id)
  const { user } = useAuthStore()
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState(false)
  const [file, setFile] = useState<File | null>(null)
  const [fileType, setFileType] = useState<AttachmentType>('LAB_REPORT')
  const [fileError, setFileError] = useState<string | null>(null)
  const [downloadError, setDownloadError] = useState<string | null>(null)
  const fileInput = useRef<HTMLInputElement>(null)

  const recordQuery = useQuery({ queryKey: ['record', id], queryFn: () => fetchRecord(id), enabled: id > 0 })
  const attachmentsQuery = useQuery({
    queryKey: ['record', id, 'attachments'],
    queryFn: () => fetchAttachments(id),
    enabled: recordQuery.isSuccess,
  })

  const record = recordQuery.data
  const isAuthor = !!record && user?.role === 'DOCTOR' && record.doctorUserId === user.id
  const isOwner = !!record && user?.role === 'PATIENT' && record.patientId === user.id
  const canUpload = isAuthor || isOwner

  const save = useMutation({
    mutationFn: (fields: Parameters<typeof updateRecord>[1]) => updateRecord(id, fields),
    onSuccess: (updated) => {
      queryClient.setQueryData(['record', id], updated)
      queryClient.invalidateQueries({ queryKey: ['records'] })
      setEditing(false)
    },
  })

  const upload = useMutation({
    mutationFn: () => uploadAttachment(id, file as File, fileType),
    onSuccess: () => {
      setFile(null)
      if (fileInput.current) fileInput.current.value = ''
      queryClient.invalidateQueries({ queryKey: ['record', id] })
      queryClient.invalidateQueries({ queryKey: ['records'] })
    },
  })

  const onDownload = async (a: RecordAttachment) => {
    setDownloadError(null)
    try {
      await downloadAttachment(a)
    } catch (err) {
      setDownloadError(apiErrorMessage(err, 'Download failed'))
    }
  }

  if (recordQuery.isLoading) {
    return <p className="max-w-4xl mx-auto px-4 py-8 text-sm text-slate-500">Loading record…</p>
  }
  if (recordQuery.isError || !record) {
    return (
      <div className="max-w-4xl mx-auto px-4 py-8 space-y-3">
        <div className="rounded-xl bg-danger-50 border border-danger-500/30 p-4 text-sm text-danger-700">
          {apiErrorMessage(recordQuery.error, 'Record not found')}
        </div>
        <Link to="/records" className="text-sm font-semibold text-primary-600">← Back to records</Link>
      </div>
    )
  }

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-start sm:justify-between gap-3">
        <div>
          <Link to="/records" className="text-xs font-semibold text-primary-600 hover:text-primary-700">← Records</Link>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight mt-1 flex flex-wrap items-center gap-2">
            {record.title}
            {record.confidential && (
              <span className="text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full border bg-danger-50 text-danger-600 border-danger-500/30">
                Confidential
              </span>
            )}
          </h1>
          <p className="text-sm text-slate-500 mt-1">
            {record.patientName ?? `Patient #${record.patientId}`} · {record.doctorName ?? 'Unknown doctor'}
            {record.specialization ? ` (${record.specialization})` : ''}
          </p>
        </div>
        <div className="flex gap-2">
          {user?.role === 'DOCTOR' && (
            <Link to={`/records?patientId=${record.patientId}`}
              className="px-3.5 py-1.5 text-xs font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg border border-slate-200">
              Patient history
            </Link>
          )}
          {isAuthor && !editing && (
            <button type="button" onClick={() => setEditing(true)}
              className="px-3.5 py-1.5 text-xs font-semibold text-white bg-primary-600 hover:bg-primary-700 rounded-lg shadow-sm">
              Edit
            </button>
          )}
        </div>
      </div>

      <section className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm">
        {editing ? (
          <RecordForm
            initial={{
              title: record.title,
              diagnosis: record.diagnosis ?? '',
              clinicalNotes: record.clinicalNotes ?? '',
              followUpDate: record.followUpDate,
              confidential: record.confidential,
            }}
            submitLabel="Save changes"
            pending={save.isPending}
            error={save.isError ? apiErrorMessage(save.error, 'Could not save') : null}
            onCancel={() => setEditing(false)}
            onSubmit={(fields) => save.mutate(fields)}
          />
        ) : (
          <dl className="grid sm:grid-cols-3 gap-x-6 gap-y-4 text-sm">
            <div className="sm:col-span-3">
              <dt className="text-xs font-semibold uppercase tracking-wide text-slate-500">Diagnosis</dt>
              <dd className="text-slate-800 mt-1">{record.diagnosis ?? '—'}</dd>
            </div>
            <div className="sm:col-span-3">
              <dt className="text-xs font-semibold uppercase tracking-wide text-slate-500">Clinical notes</dt>
              <dd className="text-slate-800 mt-1 whitespace-pre-wrap">{record.clinicalNotes ?? '—'}</dd>
            </div>
            <div>
              <dt className="text-xs font-semibold uppercase tracking-wide text-slate-500">Appointment</dt>
              <dd className="text-slate-800 mt-1">{record.appointmentTime ? formatDateTime(record.appointmentTime) : '—'}</dd>
            </div>
            <div>
              <dt className="text-xs font-semibold uppercase tracking-wide text-slate-500">Follow-up</dt>
              <dd className="text-slate-800 mt-1">
                {record.followUpDate ? new Date(`${record.followUpDate}T00:00:00`).toLocaleDateString() : '—'}
              </dd>
            </div>
            <div>
              <dt className="text-xs font-semibold uppercase tracking-wide text-slate-500">Last updated</dt>
              <dd className="text-slate-800 mt-1">{formatDateTime(record.updatedAt)}</dd>
            </div>
          </dl>
        )}
      </section>

      <RecordPrescriptions recordId={record.id} canCreate={isAuthor} />

      <section className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm space-y-4">
        <h2 className="font-bold text-slate-900">Attachments</h2>

        {attachmentsQuery.isLoading && <p className="text-sm text-slate-500">Loading files…</p>}
        {attachmentsQuery.data?.length === 0 && <p className="text-sm text-slate-500">No files attached.</p>}
        {downloadError && (
          <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">{downloadError}</div>
        )}

        <ul className="divide-y divide-slate-100">
          {attachmentsQuery.data?.map((a) => (
            <li key={a.id} className="py-3 flex items-center gap-3">
              <div className="flex-1 min-w-0">
                <p className="text-sm font-semibold text-slate-800 truncate">{a.originalFilename}</p>
                <p className="text-xs text-slate-500">
                  {ATTACHMENT_TYPE_LABELS[a.attachmentType]} · {formatSize(a.fileSizeBytes)} · uploaded by{' '}
                  {a.uploadedByName ?? `user #${a.uploadedById}`} on {formatDateTime(a.uploadedAt)}
                </p>
              </div>
              <button type="button" onClick={() => onDownload(a)}
                className="px-3 py-1.5 text-xs font-semibold text-primary-700 bg-primary-50 hover:bg-primary-100 rounded-lg border border-primary-200">
                Download
              </button>
            </li>
          ))}
        </ul>

        {canUpload && (
          <form
            className="border-t border-slate-100 pt-4 flex flex-col sm:flex-row sm:items-center gap-3"
            onSubmit={(e) => {
              e.preventDefault()
              if (file) upload.mutate()
            }}
          >
            <input
              ref={fileInput}
              type="file"
              accept={ACCEPT}
              onChange={(e) => {
                const f = e.target.files?.[0] ?? null
                setFileError(f && f.size > MAX_BYTES ? 'File is larger than 10 MB' : null)
                setFile(f && f.size <= MAX_BYTES ? f : null)
                upload.reset()
              }}
              className="text-sm text-slate-600 file:mr-3 file:px-3 file:py-1.5 file:rounded-lg file:border-0 file:bg-slate-100 file:text-slate-700 file:font-semibold"
            />
            <select value={fileType} onChange={(e) => setFileType(e.target.value as AttachmentType)}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm">
              {Object.entries(ATTACHMENT_TYPE_LABELS).map(([v, label]) => (
                <option key={v} value={v}>{label}</option>
              ))}
            </select>
            <button type="submit" disabled={!file || upload.isPending}
              className="px-4 py-1.5 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 disabled:opacity-60 rounded-lg shadow-sm">
              {upload.isPending ? 'Uploading…' : 'Upload'}
            </button>
          </form>
        )}
        {canUpload && <p className="text-xs text-slate-400">PDF, PNG or JPEG, up to 10 MB. Synthetic documents only.</p>}
        {(fileError || upload.isError) && (
          <div className="rounded-lg bg-danger-50 border border-danger-500/30 p-3 text-sm text-danger-700">
            {fileError ?? apiErrorMessage(upload.error, 'Upload failed')}
          </div>
        )}
      </section>
    </div>
  )
}
