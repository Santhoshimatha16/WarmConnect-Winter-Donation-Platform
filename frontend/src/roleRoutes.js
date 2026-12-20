const ROLE_DASHBOARD_PATHS = Object.freeze({
  DONOR: '/donor',
  VOLUNTEER: '/volunteer',
  BENEFICIARY: '/beneficiary',
  ADMIN: '/admin',
})

export function getRoleDashboardPath(role) {
  return ROLE_DASHBOARD_PATHS[role] ?? '/account'
}
