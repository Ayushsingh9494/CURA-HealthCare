import apiClient from './client'
import type { Appointment, BookAppointmentPayload } from '../types/appointment'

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
