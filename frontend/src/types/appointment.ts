export type SlotType = 'IN_PERSON' | 'VIDEO'

export type AppointmentStatus = 'PENDING' | 'CONFIRMED' | 'CANCELLED' | 'COMPLETED' | 'NO_SHOW'

export interface Slot {
  id: number
  doctorId: number
  startTime: string
  endTime: string
  slotType: SlotType
  booked: boolean
}

export interface Appointment {
  id: number
  patientId: number
  patientName: string | null
  doctorId: number
  doctorName: string
  specialization: string
  hospitalName: string | null
  slotId: number
  startTime: string
  endTime: string
  appointmentType: SlotType
  status: AppointmentStatus
  reason: string | null
  patientNotes: string | null
  doctorNotes: string | null
  videoRoomId: string | null
  createdAt: string
  updatedAt: string
}

export interface BookAppointmentPayload {
  slotId: number
  reason?: string
  patientNotes?: string
}

export type DoctorSettableStatus = 'CONFIRMED' | 'COMPLETED' | 'NO_SHOW'

export interface UpdateStatusPayload {
  status: DoctorSettableStatus
  doctorNotes?: string
}

export interface CreateSlotsPayload {
  startTime: string
  durationMinutes: number
  count: number
  slotType: SlotType
}
