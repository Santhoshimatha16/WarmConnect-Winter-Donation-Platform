import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import Button from '../../components/Button.jsx'
import FormField from '../../components/FormField.jsx'
import InlineAlert from '../../components/InlineAlert.jsx'
import LoadingIndicator from '../../components/LoadingIndicator.jsx'
import useAuth from '../../hooks/useAuth.js'

const roles = [
  {
    value: 'DONOR',
    title: 'I can give',
    description: 'Share winter essentials with a neighbor.',
    icon: '♡',
  },
  {
    value: 'BENEFICIARY',
    title: 'I need support',
    description: 'Request winter essentials for yourself or family.',
    icon: '⌂',
  },
]

function isValidPassword(password) {
  const bytes = new TextEncoder().encode(password).length
  return (
    password.length >= 12 &&
    bytes <= 72 &&
    /\p{Uppercase}/u.test(password) &&
    /\p{Lowercase}/u.test(password) &&
    /\p{Nd}/u.test(password) &&
    /[^\p{L}\p{Nd}]/u.test(password)
  )
}

export default function RegisterPage() {
  const { register } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [phone, setPhone] = useState('')
  const [password, setPassword] = useState('')
  const [role, setRole] = useState(
    roles.some((option) => option.value === location.state?.role)
      ? location.state.role
      : 'DONOR',
  )
  const [error, setError] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)

  async function handleSubmit(event) {
    event.preventDefault()
    setError('')

    if (!isValidPassword(password)) {
      setError(
        'Use at least 12 characters with uppercase, lowercase, a number, and a special character. Passwords must be at most 72 UTF-8 bytes.',
      )
      return
    }
    if (!/^\+?[1-9][0-9]{7,14}$/.test(phone.trim())) {
      setError('Enter a valid phone number in international format, such as +14155550123.')
      return
    }

    setIsSubmitting(true)
    try {
      const identity = await register({
        fullName: fullName.trim(),
        email: email.trim(),
        phone: phone.trim(),
        password,
        role,
      })
      navigate('/login', {
        replace: true,
        state: { registeredEmail: identity.email },
      })
    } catch (requestError) {
      setError(requestError.message)
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <section className="auth-layout auth-layout--register">
      <div className="auth-story auth-story--register">
        <span className="eyebrow eyebrow--light"><span className="eyebrow__dot" /> Neighbors helping neighbors</span>
        <h1>There’s a place for <span>your kindness.</span></h1>
        <p>Join a caring community making winter a little warmer, one connection at a time.</p>
        <div className="auth-story__promise">
          <span aria-hidden="true">✳</span>
          <div>
            <strong>Simple. Thoughtful. Local.</strong>
            <small>Start with the kind of help that feels right to you.</small>
          </div>
        </div>
        <div className="auth-story__snow auth-story__snow--one" aria-hidden="true">✳</div>
        <div className="auth-story__snow auth-story__snow--two" aria-hidden="true">✳</div>
      </div>

      <div className="auth-panel">
        <div className="auth-panel__heading">
          <span className="eyebrow">A warmer winter starts here</span>
          <h2>Create your account</h2>
          <p>Tell us a little about yourself to get connected.</p>
        </div>

        <InlineAlert>{error}</InlineAlert>

        <form className="auth-form" onSubmit={handleSubmit}>
          <fieldset className="role-picker">
            <legend>How would you like to connect?</legend>
            <div className="role-picker__options">
              {roles.map((option) => (
                <label
                  className={`role-option${role === option.value ? ' role-option--selected' : ''}`}
                  htmlFor={`role-${option.value.toLowerCase()}`}
                  key={option.value}
                >
                  <input
                    id={`role-${option.value.toLowerCase()}`}
                    type="radio"
                    name="role"
                    value={option.value}
                    checked={role === option.value}
                    onChange={() => setRole(option.value)}
                  />
                  <span className="role-option__icon" aria-hidden="true">{option.icon}</span>
                  <span className="role-option__copy">
                    <strong>{option.title}</strong>
                    <small>{option.description}</small>
                  </span>
                  <span className="role-option__radio" aria-hidden="true" />
                </label>
              ))}
            </div>
          </fieldset>

          <FormField
            id="register-full-name"
            label="Full name"
            type="text"
            autoComplete="name"
            value={fullName}
            onChange={(event) => setFullName(event.target.value)}
            placeholder="Your name"
            required
            maxLength={100}
          />
          <div className="auth-form__row">
            <FormField
              id="register-email"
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
              id="register-phone"
              label="Phone number"
              type="tel"
              autoComplete="tel"
              value={phone}
              onChange={(event) => setPhone(event.target.value)}
              placeholder="+14155550123"
              required
              maxLength={16}
              hint="Use international format"
            />
          </div>
          <FormField
            id="register-password"
            label="Create a password"
            type="password"
            autoComplete="new-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            placeholder="At least 12 characters"
            required
            minLength={12}
            maxLength={72}
            hint="Include uppercase, lowercase, a number and a symbol."
          />
          <Button className="auth-form__submit" type="submit" disabled={isSubmitting}>
            {isSubmitting ? (
              <LoadingIndicator label="Creating account" />
            ) : (
              <>Create account <span aria-hidden="true">→</span></>
            )}
          </Button>
          <p className="auth-form__fine-print">
            By joining, you agree to treat every neighbor with care and respect.
          </p>
        </form>

        <p className="auth-panel__switch">
          Already part of WarmConnect? <Link to="/login">Sign in</Link>
        </p>
      </div>
    </section>
  )
}
