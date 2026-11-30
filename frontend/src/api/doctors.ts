import apiClient from './client'
import type { Doctor, DoctorSearchParams, Hospital } from '../types/doctor'
import type { Slot } from '../types/appointment'

interface Envelope<T> {
  success: boolean
  data: T
}

export async function fetchDoctors(params: DoctorSearchParams = {}): Promise<Doctor[]> {
  // Drop empty filters so the backend treats them as "any".
  const query = Object.fromEntries(
    Object.entries(params).filter(([, v]) => v !== undefined && v !== ''),
  )
  const response = await apiClient.get<Envelope<Doctor[]>>('/doctors', { params: query })
  return response.data.data
}

export async function fetchDoctor(id: number): Promise<Doctor> {
  const response = await apiClient.get<Envelope<Doctor>>(`/doctors/${id}`)
  return response.data.data
}

export async function fetchDoctorSlots(id: number): Promise<Slot[]> {
  const response = await apiClient.get<Envelope<Slot[]>>(`/doctors/${id}/slots`)
  return response.data.data
}

export async function fetchHospitals(): Promise<Hospital[]> {
  const response = await apiClient.get<Envelope<Hospital[]>>('/hospitals')
  return response.data.data
}
