import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  fetchNotifications,
  fetchUnreadCount,
  markAllNotificationsRead,
  markNotificationRead,
} from '../../api/reminders'
import { formatDateTime } from '../../lib/format'

/** Navbar bell: unread badge (refreshed every 30 s) and a dropdown of recent in-app notifications. */
export default function NotificationBell() {
  const [open, setOpen] = useState(false)
  const ref = useRef<HTMLDivElement>(null)
  const navigate = useNavigate()
  const queryClient = useQueryClient()

  const unread = useQuery({ queryKey: ['notifications', 'unread'], queryFn: fetchUnreadCount, refetchInterval: 30000 })
  const list = useQuery({ queryKey: ['notifications', 'list'], queryFn: fetchNotifications, enabled: open })

  const refresh = () => queryClient.invalidateQueries({ queryKey: ['notifications'] })
  const readOne = useMutation({ mutationFn: markNotificationRead, onSuccess: refresh })
  const readAll = useMutation({ mutationFn: markAllNotificationsRead, onSuccess: refresh })

  useEffect(() => {
    if (!open) return
    const onClick = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false)
    }
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(false)
    document.addEventListener('mousedown', onClick)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('mousedown', onClick)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  const count = unread.data ?? 0

  return (
    <div className="relative" ref={ref}>
      <button type="button" aria-label={`Notifications${count ? `, ${count} unread` : ''}`} aria-expanded={open}
        onClick={() => setOpen(!open)}
        className="relative p-2 rounded-lg text-slate-600 hover:text-primary-600 hover:bg-slate-100">
        <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true">
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.8}
            d="M15 17h5l-1.4-1.4A2 2 0 0118 14.2V11a6 6 0 10-12 0v3.2c0 .5-.2 1-.6 1.4L4 17h5m6 0a3 3 0 11-6 0" />
        </svg>
        {count > 0 && (
          <span data-testid="unread-badge"
            className="absolute -top-0.5 -right-0.5 min-w-[18px] h-[18px] px-1 rounded-full bg-danger-500 text-white text-[10px] font-bold flex items-center justify-center">
            {count > 9 ? '9+' : count}
          </span>
        )}
      </button>

      {open && (
        <div role="dialog" aria-label="Notifications"
          className="absolute right-0 mt-2 w-80 max-w-[calc(100vw-2rem)] bg-white rounded-xl border border-slate-200 shadow-xl z-50">
          <div className="flex items-center justify-between px-4 py-3 border-b border-slate-100">
            <span className="text-sm font-bold text-slate-900">Notifications</span>
            {count > 0 && (
              <button type="button" onClick={() => readAll.mutate()} className="text-xs font-semibold text-primary-600 hover:text-primary-700">
                Mark all read
              </button>
            )}
          </div>
          <ul className="max-h-96 overflow-y-auto divide-y divide-slate-100">
            {list.isLoading && <li className="px-4 py-3 text-sm text-slate-500">Loading…</li>}
            {list.data?.length === 0 && <li className="px-4 py-6 text-sm text-slate-500 text-center">No notifications yet.</li>}
            {list.data?.map((n) => (
              <li key={n.id}>
                <button type="button"
                  onClick={() => {
                    if (!n.readAt) readOne.mutate(n.id)
                    setOpen(false)
                    if (n.link) navigate(n.link)
                  }}
                  className={`w-full text-left px-4 py-3 hover:bg-slate-50 ${n.readAt ? '' : 'bg-primary-50/50'}`}>
                  <div className="flex items-start gap-2">
                    {!n.readAt && <span className="mt-1.5 w-2 h-2 rounded-full bg-primary-600 shrink-0" aria-label="unread" />}
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-slate-900">{n.title}</p>
                      <p className="text-xs text-slate-600 mt-0.5">{n.body}</p>
                      <p className="text-[11px] text-slate-400 mt-1">{formatDateTime(n.createdAt)}</p>
                    </div>
                  </div>
                </button>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  )
}
