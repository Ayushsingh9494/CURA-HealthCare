export type DayOfWeek = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY'

export const DAYS: { value: DayOfWeek; short: string }[] = [
  { value: 'MONDAY', short: 'Mon' },
  { value: 'TUESDAY', short: 'Tue' },
  { value: 'WEDNESDAY', short: 'Wed' },
  { value: 'THURSDAY', short: 'Thu' },
  { value: 'FRIDAY', short: 'Fri' },
  { value: 'SATURDAY', short: 'Sat' },
  { value: 'SUNDAY', short: 'Sun' },
]

export interface Reminder {
  id: number
  prescriptionItemId: number | null
  prescriptionId: number | null
  medicineName: string
  dosage: string | null
  instructions: string | null
  reminderTime: string // "HH:mm:ss"
  daysOfWeek: DayOfWeek[] // empty = every day
  timezone: string
  startDate: string
  endDate: string | null
  active: boolean
  nextDueAt: string | null
  lastSentAt: string | null
  createdAt: string
}

export interface ReminderPayload {
  prescriptionItemId?: number
  medicineName?: string
  dosage?: string
  instructions?: string
  reminderTime: string // "HH:mm"
  daysOfWeek?: DayOfWeek[]
  timezone?: string
  startDate?: string
  endDate?: string | null
  active?: boolean
}

export interface AppNotification {
  id: number
  type: 'MEDICATION_REMINDER'
  title: string
  body: string
  link: string | null
  createdAt: string
  readAt: string | null
}
