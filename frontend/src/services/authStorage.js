const SESSION_KEY = 'warmconnect.auth'
const VALID_ROLES = new Set(['DONOR', 'VOLUNTEER', 'BENEFICIARY', 'ADMIN'])
export const AUTH_UNAUTHORIZED_EVENT = 'warmconnect:unauthorized'

export function readAuthSession() {
  const savedSession = window.sessionStorage.getItem(SESSION_KEY)

  if (!savedSession) {
    return null
  }

  try {
    const session = JSON.parse(savedSession)
    const isValid =
      typeof session.accessToken === 'string' &&
      session.accessToken.length > 0 &&
      typeof session.userId === 'string' &&
      typeof session.email === 'string' &&
      VALID_ROLES.has(session.role) &&
      Number.isFinite(session.expiresAt) &&
      session.expiresAt > Date.now()

    if (isValid) {
      return session
    }
  } catch {
    window.sessionStorage.removeItem(SESSION_KEY)
    return null
  }

  window.sessionStorage.removeItem(SESSION_KEY)
  return null
}

export function saveAuthSession(session) {
  window.sessionStorage.setItem(SESSION_KEY, JSON.stringify(session))
}

export function clearAuthSession() {
  window.sessionStorage.removeItem(SESSION_KEY)
}

export function getAccessToken() {
  return readAuthSession()?.accessToken ?? null
}
