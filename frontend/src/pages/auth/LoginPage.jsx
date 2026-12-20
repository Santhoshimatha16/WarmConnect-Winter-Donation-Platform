import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import Button from '../../components/Button.jsx'
import FormField from '../../components/FormField.jsx'
import InlineAlert from '../../components/InlineAlert.jsx'
import LoadingIndicator from '../../components/LoadingIndicator.jsx'
import useAuth from '../../hooks/useAuth.js'
import { getRoleDashboardPath } from '../../roleRoutes.js'

export default function LoginPage() {
  const { login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [email, setEmail] = useState(location.state?.registeredEmail ?? '')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)

  async function handleSubmit(event) {
    event.preventDefault()
    setError('')
    setIsSubmitting(true)

    try {
      const response = await login({ email: email.trim(), password })
      navigate(getRoleDashboardPath(response.role), { replace: true })
    } catch (requestError) {
      setError(
        requestError.status === 0
          ? 'We could not reach WarmConnect. Check that the backend is running and try again.'
          : requestError.message,
      )
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <section className="auth-layout">
      <div className="auth-story auth-story--login">
        <span className="eyebrow eyebrow--light"><span className="eyebrow__dot" /> Good to have you back</span>
        <h1>Kindness is a circle. <span>Welcome back.</span></h1>
        <p>Sign in to pick up where your community needs you.</p>
        <div className="auth-story__quote">
          <span aria-hidden="true">“</span>
          <p>Warmth is something we can give each other.</p>
          <small>The WarmConnect community</small>
        </div>
        <div className="auth-story__snow auth-story__snow--one" aria-hidden="true">✳</div>
        <div className="auth-story__snow auth-story__snow--two" aria-hidden="true">✳</div>
      </div>

      <div className="auth-panel">
        <div className="auth-panel__heading">
          <span className="eyebrow">Your community is here</span>
          <h2>Welcome back</h2>
          <p>Enter your details to sign in to WarmConnect.</p>
        </div>

        <InlineAlert>{error}</InlineAlert>

        <form className="auth-form" onSubmit={handleSubmit}>
          <FormField
            id="login-email"
            label="Email address"
            type="email"
            autoComplete="email"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            placeholder="you@example.com"
            required
            maxLength={254}
          />
          <FormField
            id="login-password"
            label="Password"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            placeholder="Enter your password"
            required
            maxLength={72}
          />
          <Button className="auth-form__submit" type="submit" disabled={isSubmitting}>
            {isSubmitting ? (
              <LoadingIndicator label="Signing in" />
            ) : (
              <>Sign in <span aria-hidden="true">→</span></>
            )}
          </Button>
        </form>

        <p className="auth-panel__switch">
          New to the community? <Link to="/register">Create an account</Link>
        </p>
        <p className="auth-panel__security">
          <span aria-hidden="true">⌑</span> Your sign-in is protected with secure access tokens.
        </p>
      </div>
    </section>
  )
}
