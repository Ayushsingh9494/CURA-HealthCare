import apiClient from './client'
import type {
  Appointment,
  BookAppointmentPayload,
  CreateSlotsPayload,
  Slot,
  UpdateStatusPayload,
} from '../types/appointment'

interface Envelope<T> {
  success: boolean
  data: T
}

export async function bookAppointment(payload: BookAppointmentPayload): Promise<Appointment> {
  const response = await apiClient.post<Envelope<Appointment>>('/appointments', payload)
  return response.data.data
}

export async function fetchMyAppointments(): Promise<Appointment[]> {
  const response = await apiClient.get<Envelope<Appointment[]>>('/appointments')
  return response.data.data
}

export async function cancelAppointment(id: number): Promise<Appointment> {
  const response = await apiClient.put<Envelope<Appointment>>(`/appointments/${id}/cancel`)
  return response.data.data
}

/** Doctor only: confirm, complete or mark no-show. */
export async function updateAppointmentStatus(id: number, payload: UpdateStatusPayload): Promise<Appointment> {
  const response = await apiClient.put<Envelope<Appointment>>(`/appointments/${id}/status`, payload)
  return response.data.data
}

/** Doctor only: own upcoming slots, booked and open. */
export async function fetchMySlots(): Promise<Slot[]> {
  const response = await apiClient.get<Envelope<Slot[]>>('/doctors/me/slots')
  return response.data.data
}

/** Doctor only: publish consecutive slots. */
export async function createSlots(payload: CreateSlotsPayload): Promise<Slot[]> {
  const response = await apiClient.post<Envelope<Slot[]>>('/doctors/me/slots', payload)
  return response.data.data
}

/** Doctor only: withdraw an open slot. */
export async function deleteSlot(id: number): Promise<void> {
  await apiClient.delete(`/doctors/me/slots/${id}`)
}
