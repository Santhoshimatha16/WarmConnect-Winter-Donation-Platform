import Button from '../components/Button.jsx'
import useAuth from '../hooks/useAuth.js'
import { getRoleDashboardPath } from '../roleRoutes.js'

const roleDetails = {
  DONOR: {
    label: 'Donor',
    message: 'Your generosity can help winter essentials reach a neighbor.',
  },
  VOLUNTEER: {
    label: 'Volunteer',
    message: 'Your time and care help bring neighbors closer together.',
  },
  BENEFICIARY: {
    label: 'Beneficiary',
    message: 'You can ask for support with dignity and care.',
  },
  ADMIN: {
    label: 'Administrator',
    message: 'Coordinate donations, volunteers and requests across the community.',
  },
}

export default function AccountPage() {
  const { session } = useAuth()
  const role = roleDetails[session.role]
  const dashboardPath = getRoleDashboardPath(session.role)

  return (
    <section className="account-page">
      <div className="account-card">
        <span className="account-card__icon" aria-hidden="true">✳</span>
        <span className="eyebrow">You’re signed in</span>
        <h1>Welcome to your WarmConnect account.</h1>
        <p className="account-card__intro">{role.message}</p>
        <div className="account-details">
          <div>
            <span>Account email</span>
            <strong>{session.email}</strong>
          </div>
          <div>
            <span>Your role</span>
            <strong>{role.label}</strong>
          </div>
        </div>
        <p className="account-card__note">
          Your {role.label.toLowerCase()} workspace is ready whenever you are.
        </p>
        <div className="account-card__actions">
          <Button to={dashboardPath}>Open {role.label} dashboard</Button>
          <Button variant="quiet" to="/">Back to WarmConnect</Button>
        </div>
      </div>
    </section>
  )
}
