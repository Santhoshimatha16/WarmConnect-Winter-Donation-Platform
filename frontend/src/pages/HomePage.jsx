import { Link } from 'react-router-dom'
import Button from '../components/Button.jsx'
import useAuth from '../hooks/useAuth.js'
import { getRoleDashboardPath } from '../roleRoutes.js'

const steps = [
  {
    number: '01',
    title: 'Share what you need',
    description:
      'Beneficiaries can make a clear request for winter essentials and the support that would help most.',
  },
  {
    number: '02',
    title: 'Neighbors step forward',
    description:
      'Donors offer useful items, while volunteers help coordinate each handoff with care.',
  },
  {
    number: '03',
    title: 'Warmth finds its way',
    description:
      'Our community brings the right support closer to the people and places that need it.',
  },
]

export default function HomePage() {
  const { isAuthenticated, session } = useAuth()
  const nextPath = isAuthenticated
    ? getRoleDashboardPath(session?.role)
    : '/register'

  return (
    <>
      <div className="home-page">
        <section className="hero-section">
          <div className="hero-section__glow" aria-hidden="true" />
          <div className="hero-section__inner">
            <div className="hero-copy">
              <span className="eyebrow">
                <span className="eyebrow__dot" />
                A little more warmth, together
              </span>
              <h1>
                Winter feels
                <br />
                <span>warmer</span> when
                <br />
                we show up.
              </h1>
              <p className="hero-copy__intro">
                WarmConnect brings neighbors together to share winter essentials,
                lend a hand, and make sure no one faces the cold alone.
              </p>
              <div className="hero-copy__actions">
                <Button
                  to={nextPath}
                  state={!isAuthenticated ? { role: 'BENEFICIARY' } : undefined}
                >
                  Find or offer support
                  <span aria-hidden="true">→</span>
                </Button>
                <Link className="text-link" to="/#how-it-works">
                  See how it works <span aria-hidden="true">↘</span>
                </Link>
              </div>
              <div className="community-note">
                <span className="community-note__avatars" aria-hidden="true">
                  <span>W</span>
                  <span>+</span>
                  <span>♥</span>
                </span>
                <p>
                  <strong>Rooted in kindness.</strong> Built for every neighbor.
                </p>
              </div>
            </div>

            <div className="winter-scene" aria-label="Illustration of winter essentials ready to be shared">
              <div className="winter-scene__sun" />
              <span className="snowflake snowflake--one" aria-hidden="true">✳</span>
              <span className="snowflake snowflake--two" aria-hidden="true">✳</span>
              <span className="snowflake snowflake--three" aria-hidden="true">✳</span>
              <div className="winter-scene__hill winter-scene__hill--back" />
              <div className="winter-scene__hill winter-scene__hill--front" />
              <div className="winter-scene__house">
                <div className="winter-scene__roof" />
                <div className="winter-scene__house-body">
                  <span className="winter-scene__window winter-scene__window--left" />
                  <span className="winter-scene__door" />
                  <span className="winter-scene__window winter-scene__window--right" />
                </div>
              </div>
              <div className="winter-scene__tree winter-scene__tree--left">
                <span />
                <span />
                <span />
                <i />
              </div>
              <div className="winter-scene__tree winter-scene__tree--right">
                <span />
                <span />
                <span />
                <i />
              </div>
              <div className="warmth-card">
                <span className="warmth-card__icon" aria-hidden="true">✦</span>
                <div>
                  <strong>Warmth, delivered</strong>
                  <span>One community. Many helping hands.</span>
                </div>
                <span className="warmth-card__check" aria-hidden="true">✓</span>
              </div>
              <div className="floating-label floating-label--top">
                <span aria-hidden="true">✳</span> Every neighbor matters
              </div>
              <div className="floating-label floating-label--bottom">
                <span aria-hidden="true">♡</span> Give a little warmth
              </div>
            </div>
          </div>
        </section>

        <section className="value-strip" aria-label="WarmConnect values">
          <div className="value-strip__inner">
            <div><span>✦</span> Community-led care</div>
            <div><span>✳</span> Winter essentials</div>
            <div><span>♡</span> Support with dignity</div>
          </div>
        </section>

        <section className="how-section" id="how-it-works">
          <div className="section-heading">
            <span className="eyebrow eyebrow--center">A simple way to help</span>
            <h2>Warmth works better <span>together.</span></h2>
            <p>Every thoughtful connection can make a difficult season feel lighter.</p>
          </div>
          <div className="step-grid">
            {steps.map((step) => (
              <article className="step-card" key={step.number}>
                <span className="step-card__number">{step.number}</span>
                <span className="step-card__ornament" aria-hidden="true">
                  {step.number === '01' ? '⌂' : step.number === '02' ? '↗' : '♡'}
                </span>
                <h3>{step.title}</h3>
                <p>{step.description}</p>
              </article>
            ))}
          </div>
          <div className="how-section__cta">
            <span>There’s room for every kind of kindness.</span>
            <Button to={nextPath}>
              Join WarmConnect <span aria-hidden="true">→</span>
            </Button>
          </div>
        </section>

        <section className="closing-section">
          <div className="closing-section__content">
            <span className="closing-section__spark" aria-hidden="true">✳</span>
            <div>
              <h2>Let’s make this winter a little kinder.</h2>
              <p>Your next small step could mean a lot to someone nearby.</p>
            </div>
            <Button variant="light" to={nextPath}>
              Get started <span aria-hidden="true">→</span>
            </Button>
          </div>
        </section>
      </div>
    </>
  )
}
