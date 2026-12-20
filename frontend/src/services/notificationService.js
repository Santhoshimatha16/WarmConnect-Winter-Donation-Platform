import { apiRequest } from './api.js'
import { expectArrayResponse } from './responseValidation.js'

export async function listNotifications() {
  const notifications = await apiRequest('/notifications')
  return expectArrayResponse(notifications, 'notification list')
}

export function getUnreadNotificationCount() {
  return apiRequest('/notifications/unread-count')
}

export function markNotificationRead(notificationId) {
  return apiRequest(`/notifications/${encodeURIComponent(notificationId)}/read`, {
    method: 'PATCH',
  })
}

export function markAllNotificationsRead() {
  return apiRequest('/notifications/read-all', { method: 'PUT' })
}
