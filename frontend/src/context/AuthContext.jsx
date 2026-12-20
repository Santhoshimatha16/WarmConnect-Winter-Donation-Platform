import { useCallback, useEffect, useMemo, useState } from 'react'
import { login as loginRequest, register as registerRequest } from '../services/authService.js'
import {
  AUTH_UNAUTHORIZED_EVENT,
  clearAuthSession,
  readAuthSession,
  saveAuthSession,
} from '../services/authStorage.js'
import AuthContext from './authContext.js'

export function AuthProvider({ children }) {
  const [session, setSession] = useState(() => readAuthSession())

  const logout = useCallback(() => {
    clearAuthSession()
    setSession(null)
  }, [])

  useEffect(() => {
    window.addEventListener(AUTH_UNAUTHORIZED_EVENT, logout)
    return () => window.removeEventListener(AUTH_UNAUTHORIZED_EVENT, logout)
  }, [logout])

  useEffect(() => {
    if (!session) {
      return undefined
    }

    const remaining = Math.max(0, session.expiresAt - Date.now())
    const timeoutId = window.setTimeout(logout, remaining)
    return () => window.clearTimeout(timeoutId)
  }, [session, logout])

  const login = useCallback(async (credentials) => {
    const response = await loginRequest(credentials)
    const nextSession = {
      accessToken: response.accessToken,
      userId: response.userId,
      email: response.email,
      role: response.role,
      expiresAt: Date.now() + response.expiresIn * 1000,
    }

    saveAuthSession(nextSession)
    setSession(nextSession)
    return response
  }, [])

  const register = useCallback(
    (registration) => registerRequest(registration),
    [],
  )

  const value = useMemo(
    () => ({
      session,
      isAuthenticated: Boolean(session),
      login,
      register,
      logout,
    }),
    [session, login, register, logout],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
