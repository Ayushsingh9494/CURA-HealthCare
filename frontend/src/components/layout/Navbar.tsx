import { Link, NavLink, useNavigate } from 'react-router-dom'
import { useAuthStore } from '../../store/authStore'
import { logoutUser } from '../../api/auth'
import NotificationBell from './NotificationBell'

export default function Navbar() {
  const { user, isAuthenticated, logout } = useAuthStore()
  const navigate = useNavigate()

  const handleLogout = async () => {
    await logoutUser()
    logout()
    navigate('/login')
  }

  return (
    <header className="bg-white/80 backdrop-blur-md border-b border-slate-200 sticky top-0 z-50">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 h-16 flex items-center justify-between">
        <Link to="/" className="flex items-center gap-2">
          <div className="w-9 h-9 rounded-xl bg-primary-600 flex items-center justify-center text-white font-bold text-lg shadow-sm">
            C
          </div>
          <div className="flex flex-col">
            <span className="font-bold text-slate-900 tracking-tight leading-none text-lg">CURA</span>
            <span className="text-[10px] uppercase font-semibold text-primary-600 tracking-wider">Health Platform</span>
          </div>
        </Link>

        {isAuthenticated && (
          <nav className="flex items-center gap-1 sm:gap-2" aria-label="Main">
            {[
              { to: '/dashboard', label: 'Dashboard', show: true },
              { to: '/doctors', label: 'Doctors', show: true },
              {
                to: '/appointments',
                label: user?.role === 'DOCTOR' ? 'Schedule' : 'Appointments',
                show: user?.role === 'PATIENT' || user?.role === 'DOCTOR',
              },
              { to: '/availability', label: 'Availability', show: user?.role === 'DOCTOR' },
              { to: '/records', label: 'Records', show: user?.role === 'PATIENT' || user?.role === 'DOCTOR' },
              { to: '/reminders', label: 'Reminders', show: user?.role === 'PATIENT' },
              { to: '/triage', label: 'Symptom check', show: user?.role === 'PATIENT' },
            ]
              .filter((l) => l.show)
              .map((l) => (
                <NavLink
                  key={l.to}
                  to={l.to}
                  end={l.to !== '/doctors' && l.to !== '/records'}
                  className={({ isActive }) =>
                    `px-2.5 sm:px-3 py-1.5 text-xs sm:text-sm font-semibold rounded-lg transition-colors ${
                      isActive ? 'bg-primary-50 text-primary-700' : 'text-slate-600 hover:text-primary-600'
                    }`
                  }
                >
                  {l.label}
                </NavLink>
              ))}
          </nav>
        )}

        <div className="flex items-center gap-4">
          {isAuthenticated ? (
            <div className="flex items-center gap-3">
              <NotificationBell />
              <div className="text-right hidden sm:block">
                <p className="text-sm font-semibold text-slate-800 leading-tight">
                  {user?.firstName ? `${user.firstName} ${user.lastName || ''}` : user?.email}
                </p>
                <span className="inline-block text-[10px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full bg-primary-50 text-primary-700 border border-primary-200">
                  {user?.role || 'USER'}
                </span>
              </div>
              <button
                onClick={handleLogout}
                className="px-3.5 py-1.5 text-xs font-semibold text-slate-700 hover:text-danger-600 bg-slate-100 hover:bg-danger-50 rounded-lg border border-slate-200 hover:border-danger-200 transition-colors"
              >
                Sign out
              </button>
            </div>
          ) : (
            <div className="flex items-center gap-2">
              <Link
                to="/login"
                className="px-3.5 py-1.5 text-sm font-semibold text-slate-700 hover:text-primary-600 transition-colors"
              >
                Sign in
              </Link>
              <Link
                to="/register"
                className="px-4 py-1.5 text-sm font-semibold text-white bg-primary-600 hover:bg-primary-700 rounded-lg shadow-sm transition-colors"
              >
                Register
              </Link>
            </div>
          )}
        </div>
      </div>
    </header>
  )
}
