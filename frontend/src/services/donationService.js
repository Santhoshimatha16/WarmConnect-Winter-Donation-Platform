import { apiRequest } from './api.js'
import { expectArrayResponse } from './responseValidation.js'

const DONATION_PATH = '/donations'

export async function getMyDonations() {
  const donations = await apiRequest(`${DONATION_PATH}/mine`)
  return expectArrayResponse(donations, 'donation history')
}

export function createDonation(donation) {
  return apiRequest(DONATION_PATH, {
    method: 'POST',
    body: donation,
  })
}

export function updateDonation(donationId, donation) {
  return apiRequest(`${DONATION_PATH}/${encodeURIComponent(donationId)}`, {
    method: 'PUT',
    body: donation,
  })
}

export function cancelDonation(donationId) {
  return apiRequest(`${DONATION_PATH}/${encodeURIComponent(donationId)}/cancel`, {
    method: 'POST',
  })
}

export function uploadDonationImage(donationId, image) {
  const body = new FormData()
  body.append('image', image)
  return apiRequest(`${DONATION_PATH}/${encodeURIComponent(donationId)}/image`, {
    method: 'POST',
    body,
  })
}

export function getDonationImage(donationId) {
  return apiRequest(`${DONATION_PATH}/${encodeURIComponent(donationId)}/image`, {
    responseType: 'blob',
  })
}
