import { apiRequest } from './api.js'
import { expectArrayResponse } from './responseValidation.js'

const ADMIN_API = '/admin'
const ADMIN_REQUESTS_API = `${ADMIN_API}/beneficiary-requests`

export async function getAllDonations() {
  const donations = await apiRequest('/donations')
  return expectArrayResponse(donations, 'donation list')
}

export function getDonationDetails(donationId) {
  return apiRequest(`/donations/${encodeURIComponent(donationId)}`)
}

export function updateDonationStatus(donationId, status) {
  return apiRequest(`/donations/${encodeURIComponent(donationId)}/status`, {
    method: 'PATCH',
    body: { status },
  })
}

export async function getVolunteers() {
  const volunteers = await apiRequest(`${ADMIN_API}/volunteers`)
  return expectArrayResponse(volunteers, 'volunteer list')
}

export async function getEligibleVolunteers(pickupLocation) {
  const query = new URLSearchParams({ pickupLocation })
  const volunteers = await apiRequest(`${ADMIN_API}/volunteers/eligible?${query}`)
  return expectArrayResponse(volunteers, 'eligible volunteer list')
}

export function provisionVolunteer(volunteer) {
  return apiRequest(`${ADMIN_API}/volunteers`, {
    method: 'POST',
    body: volunteer,
  })
}

export function updateVolunteerProfile(volunteerId, profile) {
  return apiRequest(
    `${ADMIN_API}/volunteers/${encodeURIComponent(volunteerId)}/profile`,
    {
      method: 'PUT',
      body: profile,
    },
  )
}

export function assignDonationToVolunteer(donationId, volunteerId) {
  return apiRequest(
    `${ADMIN_API}/donations/${encodeURIComponent(donationId)}/assignment`,
    {
      method: 'POST',
      body: { volunteerId },
    },
  )
}

export async function getBeneficiaryRequests() {
  const requests = await apiRequest(ADMIN_REQUESTS_API)
  return expectArrayResponse(requests, 'beneficiary request list')
}

export function approveBeneficiaryRequest(requestId) {
  return apiRequest(
    `${ADMIN_REQUESTS_API}/${encodeURIComponent(requestId)}/approve`,
    { method: 'POST' },
  )
}

export function rejectBeneficiaryRequest(requestId, reason) {
  return apiRequest(
    `${ADMIN_REQUESTS_API}/${encodeURIComponent(requestId)}/reject`,
    {
      method: 'POST',
      body: { reason },
    },
  )
}

export async function getBeneficiaryRequestMatches(requestId) {
  const matches = await apiRequest(
    `${ADMIN_REQUESTS_API}/${encodeURIComponent(requestId)}/matches`,
  )
  return expectArrayResponse(matches, 'donation match list')
}

export function matchDonationToRequest(requestId, donationId) {
  return apiRequest(
    `${ADMIN_REQUESTS_API}/${encodeURIComponent(requestId)}/match`,
    {
      method: 'PUT',
      body: { donationId },
    },
  )
}

export function fulfillBeneficiaryRequest(requestId) {
  return apiRequest(
    `${ADMIN_REQUESTS_API}/${encodeURIComponent(requestId)}/fulfill`,
    { method: 'POST' },
  )
}
