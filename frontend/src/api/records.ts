import apiClient from './client'
import type {
  AttachmentType,
  CreateRecordPayload,
  MedicalRecord,
  RecordAttachment,
  RecordFields,
} from '../types/record'

interface Envelope<T> {
  success: boolean
  data: T
}

export async function fetchRecords(patientId?: number): Promise<MedicalRecord[]> {
  const response = await apiClient.get<Envelope<MedicalRecord[]>>('/records', {
    params: patientId ? { patientId } : undefined,
  })
  return response.data.data
}

export async function fetchRecord(id: number): Promise<MedicalRecord> {
  const response = await apiClient.get<Envelope<MedicalRecord>>(`/records/${id}`)
  return response.data.data
}

export async function createRecord(payload: CreateRecordPayload): Promise<MedicalRecord> {
  const response = await apiClient.post<Envelope<MedicalRecord>>('/records', payload)
  return response.data.data
}

export async function updateRecord(id: number, payload: RecordFields): Promise<MedicalRecord> {
  const response = await apiClient.put<Envelope<MedicalRecord>>(`/records/${id}`, payload)
  return response.data.data
}

export async function fetchAttachments(recordId: number): Promise<RecordAttachment[]> {
  const response = await apiClient.get<Envelope<RecordAttachment[]>>(`/records/${recordId}/attachments`)
  return response.data.data
}

export async function uploadAttachment(
  recordId: number,
  file: File,
  attachmentType: AttachmentType,
): Promise<RecordAttachment> {
  const form = new FormData()
  form.append('file', file)
  form.append('attachmentType', attachmentType)
  const response = await apiClient.post<Envelope<RecordAttachment>>(`/records/${recordId}/attachments`, form, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
  return response.data.data
}

/**
 * Downloads an attachment with the user's token (a plain <a href> would not send it)
 * and hands it to the browser as a file.
 */
export async function downloadAttachment(attachment: RecordAttachment): Promise<void> {
  const response = await apiClient.get<Blob>(`/records/attachments/${attachment.id}/download`, {
    responseType: 'blob',
  })
  const url = URL.createObjectURL(response.data)
  try {
    const a = document.createElement('a')
    a.href = url
    a.download = attachment.originalFilename
    document.body.appendChild(a)
    a.click()
    a.remove()
  } finally {
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  }
}
