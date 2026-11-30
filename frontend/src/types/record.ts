export type AttachmentType = 'LAB_REPORT' | 'IMAGING' | 'OTHER'

export const ATTACHMENT_TYPE_LABELS: Record<AttachmentType, string> = {
  LAB_REPORT: 'Lab report',
  IMAGING: 'Imaging',
  OTHER: 'Other',
}

export interface MedicalRecord {
  id: number
  patientId: number
  patientName: string | null
  doctorId: number | null
  doctorUserId: number | null
  doctorName: string | null
  specialization: string | null
  appointmentId: number | null
  appointmentTime: string | null
  title: string
  diagnosis: string | null
  clinicalNotes: string | null
  followUpDate: string | null
  confidential: boolean
  attachmentCount: number
  createdAt: string
  updatedAt: string
}

export interface RecordAttachment {
  id: number
  recordId: number
  originalFilename: string
  contentType: string
  fileSizeBytes: number
  attachmentType: AttachmentType
  uploadedById: number
  uploadedByName: string | null
  uploadedAt: string
}

export interface RecordFields {
  title: string
  diagnosis?: string
  clinicalNotes?: string
  followUpDate?: string | null
  confidential: boolean
}

export interface CreateRecordPayload extends RecordFields {
  appointmentId: number
}
