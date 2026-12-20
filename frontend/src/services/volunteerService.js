import { apiRequest } from './api.js'
import { expectArrayResponse } from './responseValidation.js'

const VOLUNTEER_API = '/volunteers/me'

export function getMyVolunteerProfile() {
  return apiRequest(`${VOLUNTEER_API}/profile`)
}

export function createMyVolunteerProfile(profile) {
  return apiRequest(`${VOLUNTEER_API}/profile`, {
    method: 'POST',
    body: profile,
  })
}

export function updateMyVolunteerProfile(profile) {
  return apiRequest(`${VOLUNTEER_API}/profile`, {
    method: 'PUT',
    body: profile,
  })
}

export async function getMyAssignedDonations() {
  const donations = await apiRequest(`${VOLUNTEER_API}/donations`)
  return expectArrayResponse(donations, 'assigned donations')
}

export function markMyDonationPickedUp(donationId) {
  return apiRequest(
    `${VOLUNTEER_API}/donations/${encodeURIComponent(donationId)}/pickup`,
    { method: 'POST' },
  )
}
