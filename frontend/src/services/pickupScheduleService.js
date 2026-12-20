import { apiRequest } from './api.js'
import { expectArrayResponse } from './responseValidation.js'

const ADMIN_DONATIONS_API = '/admin/donations'
const VOLUNTEER_PICKUP_SCHEDULE_API = '/volunteers/me/pickup-schedule'

export function scheduleDonationPickup(donationId, scheduledAt) {
  return apiRequest(
    `${ADMIN_DONATIONS_API}/${encodeURIComponent(donationId)}/pickup-schedule`,
    {
      method: 'POST',
      body: { scheduledAt },
    },
  )
}

export async function getMyPickupSchedule() {
  const schedules = await apiRequest(VOLUNTEER_PICKUP_SCHEDULE_API)
  return expectArrayResponse(schedules, 'pickup schedule')
}

export function updateMyPickupScheduleStatus(donationId, status) {
  return apiRequest(
    `${VOLUNTEER_PICKUP_SCHEDULE_API}/${encodeURIComponent(donationId)}/status`,
    {
      method: 'PATCH',
      body: { status },
    },
  )
}
