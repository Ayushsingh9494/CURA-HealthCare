import apiClient from './client'

interface Envelope<T> {
  success: boolean
  data: T
}

export interface Complaint {
  code: string
  text: string
}

export interface TriageQuestion {
  code: string
  text: string
  number: number
  screening: boolean
}

export interface TriageResult {
  urgency: 'EMERGENCY' | 'URGENT' | 'SEE_DOCTOR'
  headline: string
  advice: string
  specialty: string
  redFlag: string | null
  disclaimer: string
  modelVersion: string
}

export interface TriageSession {
  id: number
  status: 'IN_PROGRESS' | 'COMPLETED'
  complaintCode: string
  complaintText: string | null
  answered: number
  question: TriageQuestion | null
  result: TriageResult | null
  createdAt: string
  completedAt: string | null
}

export async function fetchComplaints(): Promise<Complaint[]> {
  const response = await apiClient.get<Envelope<Complaint[]>>('/triage/complaints')
  return response.data.data
}

export async function startTriage(age: number, sex: 'F' | 'M', complaintCode: string): Promise<TriageSession> {
  const response = await apiClient.post<Envelope<TriageSession>>('/triage/sessions', { age, sex, complaintCode })
  return response.data.data
}

export async function answerTriage(id: number, questionCode: string, answer: boolean): Promise<TriageSession> {
  const response = await apiClient.post<Envelope<TriageSession>>(`/triage/sessions/${id}/answers`, { questionCode, answer })
  return response.data.data
}
