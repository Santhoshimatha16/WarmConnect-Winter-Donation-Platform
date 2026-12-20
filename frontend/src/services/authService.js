import { apiRequest } from './api.js'

const REGISTRATION_ROLES = new Set(['DONOR', 'BENEFICIARY'])
const AUTHENTICATED_ROLES = new Set([
  'DONOR',
  'VOLUNTEER',
  'BENEFICIARY',
  'ADMIN',
])

export async function login(credentials) {
  const response = await apiRequest('/auth/login', {
    method: 'POST',
    body: credentials,
    authenticated: false,
  })

  if (
    typeof response?.accessToken !== 'string' ||
    response.accessToken.length === 0 ||
    response.tokenType !== 'Bearer' ||
    !Number.isFinite(response.expiresIn) ||
    response.expiresIn <= 0 ||
    typeof response.userId !== 'string' ||
    typeof response.email !== 'string' ||
    !AUTHENTICATED_ROLES.has(response.role)
  ) {
    throw new Error('The backend returned an invalid login response.')
  }

  return response
}

export async function register(registration) {
  if (!REGISTRATION_ROLES.has(registration.role)) {
    throw new Error('Public registration is limited to Donor and Beneficiary accounts.')
  }

  const identity = await apiRequest('/auth/register', {
    method: 'POST',
    body: registration,
    authenticated: false,
  })

  if (
    typeof identity?.userId !== 'string' ||
    typeof identity.email !== 'string' ||
    !REGISTRATION_ROLES.has(identity.role)
  ) {
    throw new Error('The backend returned an invalid registration response.')
  }

  return identity
}
