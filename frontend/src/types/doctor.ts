export interface Hospital {
  id: number
  name: string
  address: string
  latitude: number | null
  longitude: number | null
  phone: string | null
  email: string | null
  emergencyCapable: boolean
}

export interface Doctor {
  id: number
  userId: number
  firstName: string | null
  lastName: string | null
  fullName: string
  specialization: string
  yearsOfExperience: number | null
  consultationFee: number | null
  bio: string | null
  medicalLicenseNo: string
  acceptsVideoConsultation: boolean
  available: boolean
  hospital: Hospital | null
}

export interface DoctorSearchParams {
  name?: string
  specialization?: string
  hospitalId?: number
  video?: boolean
  available?: boolean
}

export const SPECIALIZATIONS = ['Cardiology', 'Dermatology', 'Neurology', 'General Medicine'] as const
