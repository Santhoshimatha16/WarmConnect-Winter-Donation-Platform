import { Navigate } from 'react-router-dom'
import useAuth from '../hooks/useAuth.js'
import { getRoleDashboardPath } from '../roleRoutes.js'

export default function GuestRoute({ children }) {
  const { isAuthenticated, session } = useAuth()
  const destination = getRoleDashboardPath(session?.role)
  return isAuthenticated ? <Navigate to={destination} replace /> : children
}
