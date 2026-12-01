import apiClient from './client'
import type { AppNotification, Reminder, ReminderPayload } from '../types/reminder'

interface Envelope<T> {
  success: boolean
  data: T
}

export async function fetchReminders(): Promise<Reminder[]> {
  const response = await apiClient.get<Envelope<Reminder[]>>('/reminders')
  return response.data.data
}

export async function createReminder(payload: ReminderPayload): Promise<Reminder> {
  const response = await apiClient.post<Envelope<Reminder>>('/reminders', payload)
  return response.data.data
}

export async function updateReminder(id: number, payload: ReminderPayload): Promise<Reminder> {
  const response = await apiClient.put<Envelope<Reminder>>(`/reminders/${id}`, payload)
  return response.data.data
}

export async function deactivateReminder(id: number): Promise<Reminder> {
  const response = await apiClient.delete<Envelope<Reminder>>(`/reminders/${id}`)
  return response.data.data
}

export async function fetchNotifications(): Promise<AppNotification[]> {
  const response = await apiClient.get<Envelope<AppNotification[]>>('/notifications')
  return response.data.data
}

export async function fetchUnreadCount(): Promise<number> {
  const response = await apiClient.get<Envelope<{ count: number }>>('/notifications/unread-count')
  return response.data.data.count
}

export async function markNotificationRead(id: number): Promise<AppNotification> {
  const response = await apiClient.put<Envelope<AppNotification>>(`/notifications/${id}/read`)
  return response.data.data
}

export async function markAllNotificationsRead(): Promise<number> {
  const response = await apiClient.put<Envelope<{ updated: number }>>('/notifications/read-all')
  return response.data.data.updated
}
