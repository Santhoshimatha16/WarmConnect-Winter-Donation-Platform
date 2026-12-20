import assert from 'node:assert/strict'
import { describe, it, beforeEach, afterEach } from 'node:test'
import { expectArrayResponse } from '../src/services/responseValidation.js'
import { getRoleDashboardPath } from '../src/roleRoutes.js'
import {
  clearAuthSession,
  getAccessToken,
  readAuthSession,
  saveAuthSession,
} from '../src/services/authStorage.js'

function createMemoryStorage() {
  const store = new Map()
  return {
    getItem: (key) => (store.has(key) ? store.get(key) : null),
    setItem: (key, value) => store.set(key, String(value)),
    removeItem: (key) => store.delete(key),
    clear: () => store.clear(),
  }
}

describe('responseValidation', () => {
  it('returns arrays as-is', () => {
    const items = [{ id: 1 }]
    assert.equal(expectArrayResponse(items, 'donation list'), items)
  })

  it('throws on non-array responses', () => {
    assert.throws(
      () => expectArrayResponse({ items: [] }, 'notification list'),
      /invalid notification list/i,
    )
    assert.throws(
      () => expectArrayResponse(null, 'volunteer list'),
      /invalid volunteer list/i,
    )
  })
})

describe('authStorage', () => {
  const originalWindow = globalThis.window

  beforeEach(() => {
    globalThis.window = { sessionStorage: createMemoryStorage() }
  })

  afterEach(() => {
    if (originalWindow === undefined) {
      delete globalThis.window
    } else {
      globalThis.window = originalWindow
    }
  })

  it('persists and reads a valid unexpired session', () => {
    const session = {
      accessToken: 'jwt-token',
      userId: 'user-1',
      email: 'donor@example.org',
      role: 'DONOR',
      expiresAt: Date.now() + 60_000,
    }
    saveAuthSession(session)
    assert.deepEqual(readAuthSession(), session)
    assert.equal(getAccessToken(), 'jwt-token')
  })

  it('rejects and clears expired sessions', () => {
    saveAuthSession({
      accessToken: 'expired-token',
      userId: 'user-1',
      email: 'donor@example.org',
      role: 'DONOR',
      expiresAt: Date.now() - 1_000,
    })
    assert.equal(readAuthSession(), null)
    assert.equal(getAccessToken(), null)
  })

  it('rejects sessions with unknown roles or malformed JSON', () => {
    saveAuthSession({
      accessToken: 'token',
      userId: 'user-1',
      email: 'user@example.org',
      role: 'SUPERADMIN',
      expiresAt: Date.now() + 60_000,
    })
    assert.equal(readAuthSession(), null)

    globalThis.window.sessionStorage.setItem('warmconnect.auth', '{not-json')
    assert.equal(readAuthSession(), null)
  })

  it('clears saved session on logout', () => {
    saveAuthSession({
      accessToken: 'token',
      userId: 'user-1',
      email: 'user@example.org',
      role: 'ADMIN',
      expiresAt: Date.now() + 60_000,
    })
    clearAuthSession()
    assert.equal(readAuthSession(), null)
  })
})

describe('roleRoutes', () => {
  it('maps each role to its dashboard path and falls back to /account', () => {
    assert.equal(getRoleDashboardPath('DONOR'), '/donor')
    assert.equal(getRoleDashboardPath('VOLUNTEER'), '/volunteer')
    assert.equal(getRoleDashboardPath('BENEFICIARY'), '/beneficiary')
    assert.equal(getRoleDashboardPath('ADMIN'), '/admin')
    assert.equal(getRoleDashboardPath('UNKNOWN'), '/account')
    assert.equal(getRoleDashboardPath(undefined), '/account')
  })
})
