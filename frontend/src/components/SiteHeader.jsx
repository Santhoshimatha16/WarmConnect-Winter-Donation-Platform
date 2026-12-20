import { useState } from 'react'
import { Link, NavLink } from 'react-router-dom'
import useAuth from '../hooks/useAuth.js'
import BrandMark from './BrandMark.jsx'
import Button from './Button.jsx'
import { getRoleDashboardPath } from '../roleRoutes.js'
import NotificationCenter from './NotificationCenter.jsx'

const roleLabels = {
  DONOR: 'Donor',
  VOLUNTEER: 'Volunteer',
  BENEFICIARY: 'Beneficiary',
  ADMIN: 'Administrator',
}

export default function SiteHeader() {
  const { isAuthenticated, logout, session } = useAuth()
  const [menuOpen, setMenuOpen] = useState(false)

  const closeMenu = () => setMenuOpen(false)
  const accountPath = getRoleDashboardPath(session?.role)
  const accountLinkLabel = session?.role === 'DONOR'
    ? 'My donations'
    : session?.role === 'VOLUNTEER'
      ? 'My assignments'
      : session?.role === 'BENEFICIARY'
        ? 'My requests'
        : session?.role === 'ADMIN'
          ? 'Admin dashboard'
          : 'My account'

  return (
    <header className="site-header">
      <div className="site-header__inner">
        <Link className="brand" to="/" onClick={closeMenu} aria-label="WarmConnect home">
          <BrandMark />
          <span className="brand__wordmark">
            Warm<span>Connect</span>
          </span>
        </Link>

        <button
          className="menu-toggle"
          type="button"
          aria-expanded={menuOpen}
          aria-controls="primary-navigation"
          aria-label={menuOpen ? 'Close navigation menu' : 'Open navigation menu'}
          onClick={() => setMenuOpen((open) => !open)}
        >
          <span />
          <span />
          <span />
        </button>

        <nav
          className={`primary-navigation${menuOpen ? ' primary-navigation--open' : ''}`}
          id="primary-navigation"
          aria-label="Main navigation"
        >
          <div className="primary-navigation__links">
            <NavLink to="/" end onClick={closeMenu}>
              Home
            </NavLink>
            <Link to="/#how-it-works" onClick={closeMenu}>
              How it works
            </Link>
          </div>
          <div className="primary-navigation__actions">
            {isAuthenticated ? (
              <>
                <NotificationCenter key={session.userId} userId={session.userId} />
                <Link className="account-link" to={accountPath} onClick={closeMenu}>
                  <span className="account-link__role">{roleLabels[session.role]} space</span>
                  <span>{accountLinkLabel}</span>
                </Link>
                <Button
                  variant="quiet"
                  onClick={() => {
                    logout()
                    closeMenu()
                  }}
                >
                  Sign out
                </Button>
              </>
            ) : (
              <>
                <Button variant="quiet" to="/login" onClick={closeMenu}>
                  Log in
                </Button>
                <Button to="/register" onClick={closeMenu}>
                  Create account
                </Button>
              </>
            )}
          </div>
        </nav>
      </div>
    </header>
  )
}
