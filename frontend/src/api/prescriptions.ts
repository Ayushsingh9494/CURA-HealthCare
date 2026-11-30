import apiClient from './client'
import type { ItemPayload, Prescription, VerificationStatus } from '../types/prescription'

interface Envelope<T> {
  success: boolean
  data: T
}

export async function fetchPrescriptions(recordId?: number): Promise<Prescription[]> {
  const response = await apiClient.get<Envelope<Prescription[]>>('/prescriptions', {
    params: recordId ? { recordId } : undefined,
  })
  return response.data.data
}

export async function fetchPrescription(id: number): Promise<Prescription> {
  const response = await apiClient.get<Envelope<Prescription>>(`/prescriptions/${id}`)
  return response.data.data
}

export async function createPrescription(recordId: number, notes: string, image: File | null): Promise<Prescription> {
  const form = new FormData()
  form.append('recordId', String(recordId))
  if (notes.trim()) form.append('notes', notes.trim())
  if (image) form.append('image', image)
  const response = await apiClient.post<Envelope<Prescription>>('/prescriptions', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
  return response.data.data
}

/** OCR can take a while with a real provider. */
export async function runOcr(id: number): Promise<Prescription> {
  const response = await apiClient.post<Envelope<Prescription>>(`/prescriptions/${id}/ocr`, undefined, {
    timeout: 90000,
  })
  return response.data.data
}

export async function addItem(id: number, payload: ItemPayload): Promise<Prescription> {
  const response = await apiClient.post<Envelope<Prescription>>(`/prescriptions/${id}/items`, payload)
  return response.data.data
}

export async function updateItem(id: number, itemId: number, payload: ItemPayload): Promise<Prescription> {
  const response = await apiClient.put<Envelope<Prescription>>(`/prescriptions/${id}/items/${itemId}`, payload)
  return response.data.data
}

export async function verifyPrescription(
  id: number,
  status: Exclude<VerificationStatus, 'UNVERIFIED'>,
  notes?: string,
): Promise<Prescription> {
  const response = await apiClient.put<Envelope<Prescription>>(`/prescriptions/${id}/verify`, { status, notes })
  return response.data.data
}

/** Fetches the original image with the user's token (a plain <img src> would not send it). */
export async function fetchPrescriptionImage(id: number): Promise<Blob> {
  const response = await apiClient.get<Blob>(`/prescriptions/${id}/image`, { responseType: 'blob' })
  return response.data
}
