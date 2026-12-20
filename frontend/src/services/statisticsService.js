import { apiRequest } from './api.js'

export function getAdminStatistics() {
  return apiRequest('/admin/statistics')
}

export function getDonorStatistics() {
  return apiRequest('/donors/me/statistics')
}

export function getVolunteerStatistics() {
  return apiRequest('/volunteers/me/statistics')
}

export function getBeneficiaryStatistics() {
  return apiRequest('/beneficiary/me/statistics')
}
