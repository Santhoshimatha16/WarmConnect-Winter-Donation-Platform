import { apiRequest } from './api.js'
import { expectArrayResponse } from './responseValidation.js'

const BENEFICIARY_REQUESTS_API = '/beneficiary/requests'

export function createBeneficiaryRequest(request) {
  return apiRequest(BENEFICIARY_REQUESTS_API, {
    method: 'POST',
    body: request,
  })
}

export async function getMyBeneficiaryRequests() {
  const requests = await apiRequest(BENEFICIARY_REQUESTS_API)
  return expectArrayResponse(requests, 'beneficiary request history')
}

export function getMyBeneficiaryRequest(requestId) {
  return apiRequest(
    `${BENEFICIARY_REQUESTS_API}/${encodeURIComponent(requestId)}`,
  )
}

export function cancelMyBeneficiaryRequest(requestId) {
  return apiRequest(
    `${BENEFICIARY_REQUESTS_API}/${encodeURIComponent(requestId)}/cancel`,
    { method: 'PATCH' },
  )
}

export function uploadBeneficiaryRequestImage(requestId, image) {
  const body = new FormData()
  body.append('image', image)
  return apiRequest(
    `${BENEFICIARY_REQUESTS_API}/${encodeURIComponent(requestId)}/image`,
    { method: 'POST', body },
  )
}

export function getMyBeneficiaryRequestImage(requestId) {
  return apiRequest(
    `${BENEFICIARY_REQUESTS_API}/${encodeURIComponent(requestId)}/image`,
    { responseType: 'blob' },
  )
}

export function getAdminBeneficiaryRequestImage(requestId) {
  return apiRequest(
    `/admin/beneficiary-requests/${encodeURIComponent(requestId)}/image`,
    { responseType: 'blob' },
  )
}
