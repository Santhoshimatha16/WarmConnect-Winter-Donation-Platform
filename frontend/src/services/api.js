import { AUTH_UNAUTHORIZED_EVENT, getAccessToken } from './authStorage.js'

const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '')

export class ApiError extends Error {
  constructor(message, status = 0) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

export async function apiRequest(
  path,
  { method = 'GET', body, authenticated = true, headers = {}, responseType = 'json' } = {},
) {
  const requestHeaders = new Headers(headers)
  const token = authenticated ? getAccessToken() : null
  const isFormData = typeof FormData !== 'undefined' && body instanceof FormData

  if (body !== undefined && !isFormData) {
    requestHeaders.set('Content-Type', 'application/json')
  }
  if (token) {
    requestHeaders.set('Authorization', `Bearer ${token}`)
  }

  let response
  try {
    response = await fetch(`${API_BASE_URL}${path.startsWith('/') ? path : `/${path}`}`, {
      method,
      headers: requestHeaders,
      body: body === undefined || isFormData
        ? body
        : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(
      'Unable to connect to WarmConnect. Check that the backend is running and try again.',
    )
  }

  if (response.ok && responseType === 'blob') {
    return response.blob()
  }

  const responseText = await response.text()
  let responseBody = null
  if (responseText) {
    try {
      responseBody = JSON.parse(responseText)
    } catch {
      responseBody = { message: responseText }
    }
  }

  if (!response.ok) {
    if (authenticated && response.status === 401) {
      window.dispatchEvent(new Event(AUTH_UNAUTHORIZED_EVENT))
    }
    throw new ApiError(
        responseBody?.message ||
        responseBody?.error ||
        `The request failed with status ${response.status}.`,
      response.status,
    )
  }

  return responseBody
}
