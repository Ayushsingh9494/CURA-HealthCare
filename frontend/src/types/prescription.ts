export type OcrStatus = 'NOT_REQUESTED' | 'PROCESSING' | 'COMPLETED' | 'FAILED'
export type VerificationStatus = 'UNVERIFIED' | 'VERIFIED' | 'FLAGGED'
export type ItemSource = 'OCR' | 'MANUAL'

export interface PrescriptionItem {
  id: number
  medicineName: string
  genericName: string | null
  dosage: string | null
  frequency: string | null
  duration: string | null
  instructions: string | null
  source: ItemSource
  confidence: number | null
  confidenceFlagged: boolean
  extractedText: string | null
  reviewed: boolean
  excluded: boolean
  reviewedByName: string | null
  reviewedAt: string | null
}

export interface Prescription {
  id: number
  recordId: number
  recordTitle: string
  patientId: number
  patientName: string | null
  doctorUserId: number | null
  doctorName: string | null
  createdByName: string | null
  hasImage: boolean
  originalFilename: string | null
  imageContentType: string | null
  notes: string | null
  ocrStatus: OcrStatus
  ocrProvider: string | null
  ocrConfidence: number | null
  ocrRawText: string | null
  ocrError: string | null
  ocrCompletedAt: string | null
  verificationStatus: VerificationStatus
  verifiedByName: string | null
  verifiedAt: string | null
  verificationNotes: string | null
  itemsHidden: boolean
  items: PrescriptionItem[]
  itemCount: number
  pendingReviewCount: number
  createdAt: string
  updatedAt: string
}

export interface ItemPayload {
  medicineName: string
  dosage?: string
  frequency?: string
  duration?: string
  instructions?: string
  excluded?: boolean
}
