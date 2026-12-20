import { useCallback, useEffect, useMemo, useState } from 'react'
import Button from '../../components/Button.jsx'
import FormField from '../../components/FormField.jsx'
import InlineAlert from '../../components/InlineAlert.jsx'
import LoadingIndicator from '../../components/LoadingIndicator.jsx'
import useAuth from '../../hooks/useAuth.js'
import {
  createMyVolunteerProfile,
  getMyAssignedDonations,
  getMyVolunteerProfile,
  markMyDonationPickedUp,
  updateMyVolunteerProfile,
} from '../../services/volunteerService.js'
import {
  getMyPickupSchedule,
  updateMyPickupScheduleStatus,
} from '../../services/pickupScheduleService.js'
import { getVolunteerStatistics } from '../../services/statisticsService.js'

const EMPTY_PROFILE_FORM = {
  available: true,
  serviceAreas: '',
  maxActiveAssignments: '5',
}

function getErrorMessage(error) {
  return error instanceof Error
    ? error.message
    : 'Something went wrong. Please try again.'
}

function profileFormFromResponse(profile) {
  return {
    available: profile.available,
    serviceAreas: profile.serviceAreas.join('\n'),
    maxActiveAssignments: String(profile.maxActiveAssignments),
  }
}

function sortDonations(donations) {
  return [...donations].sort((left, right) => (
    new Date(right.createdAt).getTime() - new Date(left.createdAt).getTime()
  ))
}

function sortPickupSchedules(schedules) {
  return [...schedules].sort((left, right) => (
    new Date(left.scheduledAt).getTime() - new Date(right.scheduledAt).getTime()
  ))
}

function upsertPickupSchedule(schedules, updatedSchedule) {
  return sortPickupSchedules([
    ...schedules.filter((schedule) => schedule.donationId !== updatedSchedule.donationId),
    updatedSchedule,
  ])
}

function formatCreatedDate(value) {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return 'Date unavailable'
  }
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(date)
}

function formatScheduledDate(value) {
  const date = new Date(value)
  if (!value || Number.isNaN(date.getTime())) {
    return 'Date unavailable'
  }
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(date)
}

function validateProfileForm(form, activeAssignments) {
  const errors = {}
  const serviceAreas = form.serviceAreas
    .split(/\r?\n/)
    .map((area) => area.trim())
    .filter(Boolean)
  const capacityText = form.maxActiveAssignments.trim()
  const capacity = Number(capacityText)

  if (serviceAreas.length < 1 || serviceAreas.length > 50) {
    errors.serviceAreas = 'Enter between 1 and 50 service areas.'
  } else if (serviceAreas.some((area) => area.length > 100)) {
    errors.serviceAreas = 'Each service area must be 100 characters or fewer.'
  } else if (serviceAreas.some((area) => !/[\p{L}\p{N}]/u.test(area))) {
    errors.serviceAreas = 'Each service area must include letters or numbers.'
  }

  if (!/^\d+$/.test(capacityText) || capacity < 1 || capacity > 50) {
    errors.maxActiveAssignments = 'Enter a whole number between 1 and 50.'
  } else if (capacity < Math.max(1, activeAssignments)) {
    errors.maxActiveAssignments =
      'Capacity cannot be lower than your current active assignments.'
  }

  return {
    errors,
    request: {
      available: form.available,
      serviceAreas,
      maxActiveAssignments: capacity,
    },
  }
}

function SummaryCard({ label, value, icon, accent }) {
  return (
    <article className={`volunteer-summary-card volunteer-summary-card--${accent}`}>
      <span className="volunteer-summary-card__icon" aria-hidden="true">{icon}</span>
      <span className="volunteer-summary-card__value">{value}</span>
      <span className="volunteer-summary-card__label">{label}</span>
    </article>
  )
}

function DonationCard({ donation, isPickingUp, isScheduled, onPickup }) {
  const canPickUp = donation.status === 'ASSIGNED' && !isScheduled
  const statusLabel = donation.status === 'PICKED_UP' ? 'Picked up' : 'Assigned'

  return (
    <article className="volunteer-donation-card">
      <div className="volunteer-donation-card__top">
        <div>
          <span className="volunteer-donation-card__type">{donation.itemType}</span>
          <span className="volunteer-donation-card__id">ID: {donation.donationId}</span>
        </div>
        <span className={`volunteer-status volunteer-status--${donation.status.toLowerCase()}`}>
          <span aria-hidden="true">{canPickUp ? '↗' : '✓'}</span>
          {statusLabel}
        </span>
      </div>
      <dl className="volunteer-donation-card__details">
        <div>
          <dt>Quantity</dt>
          <dd>{donation.quantity}</dd>
        </div>
        <div>
          <dt>Pickup location</dt>
          <dd>{donation.pickupLocation}</dd>
        </div>
        <div>
          <dt>Created</dt>
          <dd>{formatCreatedDate(donation.createdAt)}</dd>
        </div>
      </dl>
      {canPickUp && (
        <div className="volunteer-donation-card__actions">
          <Button
            onClick={() => onPickup(donation)}
            disabled={isPickingUp}
          >
            {isPickingUp
              ? <LoadingIndicator label="Updating pickup" />
              : <>Confirm pickup <span aria-hidden="true">→</span></>}
          </Button>
        </div>
      )}
      {donation.status === 'ASSIGNED' && isScheduled && (
        <p className="volunteer-schedule-note">
          Use the pickup schedule below to update this donation.
        </p>
      )}
    </article>
  )
}

function PickupScheduleCard({ schedule, isUpdating, isBusy, onStatusChange }) {
  const nextStatus = schedule.pickupScheduleStatus === 'SCHEDULED'
    ? 'IN_PROGRESS'
    : schedule.pickupScheduleStatus === 'IN_PROGRESS'
      ? 'COMPLETED'
      : ''
  const actionLabel = nextStatus === 'IN_PROGRESS'
    ? 'Start pickup'
    : nextStatus === 'COMPLETED'
      ? 'Complete pickup'
      : ''

  return (
    <article className="volunteer-donation-card volunteer-schedule-card">
      <div className="volunteer-donation-card__top">
        <div>
          <span className="volunteer-donation-card__type">
            {schedule.itemType} · {schedule.quantity} items
          </span>
          <span className="volunteer-donation-card__id">
            Donation ID: {schedule.donationId}
          </span>
        </div>
        <span className={`volunteer-status volunteer-status--${schedule.pickupScheduleStatus.toLowerCase()}`}>
          {schedule.pickupScheduleStatus.replaceAll('_', ' ')}
        </span>
      </div>
      <dl className="volunteer-donation-card__details volunteer-schedule-card__details">
        <div>
          <dt>Scheduled pickup</dt>
          <dd>{formatScheduledDate(schedule.scheduledAt)}</dd>
        </div>
        <div>
          <dt>Pickup location</dt>
          <dd>{schedule.pickupLocation}</dd>
        </div>
        <div>
          <dt>Donation status</dt>
          <dd>{schedule.donationStatus.replaceAll('_', ' ')}</dd>
        </div>
      </dl>
      {nextStatus && (
        <div className="volunteer-donation-card__actions">
          <Button
            onClick={() => onStatusChange(schedule, nextStatus)}
            disabled={isBusy}
          >
            {isUpdating
              ? <LoadingIndicator label="Updating schedule" />
              : <>{actionLabel} <span aria-hidden="true">→</span></>}
          </Button>
        </div>
      )}
    </article>
  )
}

export default function VolunteerDashboardPage() {
  const { session } = useAuth()
  const [profile, setProfile] = useState(null)
  const [profileForm, setProfileForm] = useState(EMPTY_PROFILE_FORM)
  const [profileLoading, setProfileLoading] = useState(true)
  const [profileLoadError, setProfileLoadError] = useState('')
  const [profileSaving, setProfileSaving] = useState(false)
  const [profileFeedback, setProfileFeedback] = useState({ message: '', tone: 'error' })
  const [profileFieldErrors, setProfileFieldErrors] = useState({})
  const [donations, setDonations] = useState([])
  const [donationsLoading, setDonationsLoading] = useState(true)
  const [donationsError, setDonationsError] = useState('')
  const [statistics, setStatistics] = useState(null)
  const [statisticsLoading, setStatisticsLoading] = useState(true)
  const [statisticsError, setStatisticsError] = useState('')
  const [pickupSchedules, setPickupSchedules] = useState([])
  const [pickupSchedulesLoading, setPickupSchedulesLoading] = useState(true)
  const [pickupSchedulesError, setPickupSchedulesError] = useState('')
  const [pickupScheduleFeedback, setPickupScheduleFeedback] = useState({
    message: '',
    tone: 'error',
  })
  const [updatingScheduleId, setUpdatingScheduleId] = useState('')
  const [pickupFeedback, setPickupFeedback] = useState({ message: '', tone: 'error' })
  const [pickingUpId, setPickingUpId] = useState('')

  const refreshStatistics = useCallback(async () => {
    setStatisticsLoading(true)
    setStatisticsError('')
    try {
      setStatistics(await getVolunteerStatistics())
    } catch (error) {
      setStatisticsError(getErrorMessage(error))
    } finally {
      setStatisticsLoading(false)
    }
  }, [])

  const refreshProfile = useCallback(async () => {
    setProfileLoading(true)
    setProfileLoadError('')
    try {
      const result = await getMyVolunteerProfile()
      setProfile(result)
      setProfileForm(profileFormFromResponse(result))
    } catch (error) {
      if (error.status === 404) {
        setProfile(null)
        setProfileForm(EMPTY_PROFILE_FORM)
      } else {
        setProfileLoadError(getErrorMessage(error))
      }
    } finally {
      setProfileLoading(false)
    }
  }, [])

  const refreshDonations = useCallback(async () => {
    setDonationsLoading(true)
    setDonationsError('')
    try {
      const result = await getMyAssignedDonations()
      setDonations(sortDonations(result))
      await refreshStatistics()
    } catch (error) {
      setDonationsError(getErrorMessage(error))
    } finally {
      setDonationsLoading(false)
    }
  }, [refreshStatistics])

  const refreshPickupSchedules = useCallback(async () => {
    setPickupSchedulesLoading(true)
    setPickupSchedulesError('')
    try {
      const result = await getMyPickupSchedule()
      setPickupSchedules(sortPickupSchedules(result))
    } catch (error) {
      setPickupSchedulesError(getErrorMessage(error))
    } finally {
      setPickupSchedulesLoading(false)
    }
  }, [])

  useEffect(() => {
    let active = true
    getMyVolunteerProfile()
      .then((result) => {
        if (active) {
          setProfile(result)
          setProfileForm(profileFormFromResponse(result))
        }
      })
      .catch((error) => {
        if (active && error.status === 404) {
          setProfile(null)
          setProfileForm(EMPTY_PROFILE_FORM)
        } else if (active) {
          setProfileLoadError(getErrorMessage(error))
        }
      })
      .finally(() => {
        if (active) {
          setProfileLoading(false)
        }
      })
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    let active = true
    getVolunteerStatistics()
      .then((result) => {
        if (active) {
          setStatistics(result)
        }
      })
      .catch((error) => {
        if (active) {
          setStatisticsError(getErrorMessage(error))
        }
      })
      .finally(() => {
        if (active) {
          setStatisticsLoading(false)
        }
      })
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    let active = true
    getMyPickupSchedule()
      .then((result) => {
        if (active) {
          setPickupSchedules(sortPickupSchedules(result))
        }
      })
      .catch((error) => {
        if (active) {
          setPickupSchedulesError(getErrorMessage(error))
        }
      })
      .finally(() => {
        if (active) {
          setPickupSchedulesLoading(false)
        }
      })
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    let active = true
    getMyAssignedDonations()
      .then((result) => {
        if (active) {
          setDonations(sortDonations(result))
        }
      })
      .catch((error) => {
        if (active) {
          setDonationsError(getErrorMessage(error))
        }
      })
      .finally(() => {
        if (active) {
          setDonationsLoading(false)
        }
      })
    return () => {
      active = false
    }
  }, [])

  const scheduledDonationIds = useMemo(
    () => new Set(
      pickupSchedules
        .filter((schedule) => (
          schedule.pickupScheduleStatus === 'SCHEDULED' ||
          schedule.pickupScheduleStatus === 'IN_PROGRESS'
        ))
        .map((schedule) => schedule.donationId),
    ),
    [pickupSchedules],
  )

  function updateProfileForm(field, value) {
    setProfileForm((current) => ({ ...current, [field]: value }))
    setProfileFieldErrors((current) => ({ ...current, [field]: '' }))
    setProfileFeedback({ message: '', tone: 'error' })
  }

  async function handleProfileSubmit(event) {
    event.preventDefault()
    setProfileFeedback({ message: '', tone: 'error' })
    const { errors, request } = validateProfileForm(
      profileForm,
      profile?.activeAssignments ?? 0,
    )
    setProfileFieldErrors(errors)
    if (Object.keys(errors).length > 0) {
      return
    }

    setProfileSaving(true)
    try {
      if (profile) {
        await updateMyVolunteerProfile(request)
        setProfileFeedback({ message: 'Your volunteer profile has been updated.', tone: 'success' })
      } else {
        await createMyVolunteerProfile(request)
        setProfileFeedback({ message: 'Your volunteer profile is complete.', tone: 'success' })
      }
      await refreshProfile()
    } catch (error) {
      setProfileFeedback({ message: getErrorMessage(error), tone: 'error' })
    } finally {
      setProfileSaving(false)
    }
  }

  async function handlePickup(donation) {
    if (donation.status !== 'ASSIGNED') {
      return
    }
    const confirmed = window.confirm(
      `Confirm that you picked up donation ${donation.donationId}?`,
    )
    if (!confirmed) {
      return
    }

    setPickupFeedback({ message: '', tone: 'error' })
    setPickingUpId(donation.donationId)
    try {
      await markMyDonationPickedUp(donation.donationId)
      setPickupFeedback({ message: 'Pickup confirmed. Your assignment list is up to date.', tone: 'success' })
      await Promise.all([refreshDonations(), refreshProfile()])
    } catch (error) {
      setPickupFeedback({ message: getErrorMessage(error), tone: 'error' })
    } finally {
      setPickingUpId('')
    }
  }

  async function handlePickupScheduleStatusChange(schedule, nextStatus) {
    const currentStatus = schedule.pickupScheduleStatus
    const isAllowedTransition =
      currentStatus === 'SCHEDULED' && nextStatus === 'IN_PROGRESS' ||
      currentStatus === 'IN_PROGRESS' && nextStatus === 'COMPLETED'
    if (!isAllowedTransition || updatingScheduleId) {
      return
    }

    const action = nextStatus === 'IN_PROGRESS' ? 'start' : 'complete'
    if (!window.confirm(
      `Confirm that you want to ${action} pickup ${schedule.donationId}?`,
    )) {
      return
    }

    setPickupScheduleFeedback({ message: '', tone: 'error' })
    setUpdatingScheduleId(schedule.donationId)
    try {
      const updatedSchedule = await updateMyPickupScheduleStatus(
        schedule.donationId,
        nextStatus,
      )
      setPickupScheduleFeedback({
        message: nextStatus === 'COMPLETED'
          ? 'Pickup completed. The donation is now marked as picked up.'
          : 'Pickup started. Your schedule has been updated.',
        tone: 'success',
      })
      await Promise.all([refreshPickupSchedules(), refreshDonations()])
      setPickupSchedules((current) => upsertPickupSchedule(current, updatedSchedule))
      setDonations((current) => current.map((donation) => (
        donation.donationId === updatedSchedule.donationId
          ? { ...donation, status: updatedSchedule.donationStatus }
          : donation
      )))
    } catch (error) {
      setPickupScheduleFeedback({ message: getErrorMessage(error), tone: 'error' })
    } finally {
      setUpdatingScheduleId('')
    }
  }

  const profileIsComplete = Boolean(
    profile &&
    profile.serviceAreas.length > 0 &&
    profile.maxActiveAssignments >= 1,
  )
  return (
    <section className="volunteer-dashboard">
      <div className="volunteer-dashboard__inner">
        <header className="volunteer-welcome">
          <div>
            <span className="eyebrow"><span className="eyebrow__dot" /> Your volunteer space</span>
            <h1>Welcome back.</h1>
            <p>
              Every pickup brings warmth one step closer to a neighbor who needs it.
            </p>
            <span className="volunteer-welcome__identity">
              Signed in as <strong>{session.email}</strong>
            </span>
          </div>
          <div className="volunteer-welcome__mark" aria-hidden="true">
            <span>✳</span>
            <small>Care in<br />motion</small>
          </div>
        </header>

        <section className="volunteer-summary" aria-labelledby="volunteer-summary-title">
          <div className="volunteer-section-heading">
            <div>
              <span className="eyebrow">Your community impact</span>
              <h2 id="volunteer-summary-title">Assignment overview</h2>
            </div>
          </div>
          <div className="volunteer-summary__grid">
            <SummaryCard
              label="Donations handled"
              value={statisticsLoading || !statistics ? '—' : statistics.totalDonationsHandled}
              icon="✦"
              accent="total"
            />
            <SummaryCard
              label="Assigned"
              value={statisticsLoading || !statistics ? '—' : statistics.assignedDonations}
              icon="↗"
              accent="assigned"
            />
            <SummaryCard
              label="Picked up"
              value={statisticsLoading || !statistics ? '—' : statistics.pickedUpDonations}
              icon="✓"
              accent="picked-up"
            />
            <SummaryCard
              label="Completed pickups"
              value={statisticsLoading || !statistics ? '—' : statistics.completedPickups}
              icon="✓"
              accent="picked-up"
            />
            <SummaryCard
              label="Upcoming pickups"
              value={statisticsLoading || !statistics ? '—' : statistics.upcomingPickupSchedules}
              icon="◷"
              accent="assigned"
            />
            <SummaryCard
              label="Profile"
              value={profileLoading || profileLoadError
                ? '—'
                : profileIsComplete
                  ? 'Complete'
                  : 'Setup needed'}
              icon={profileIsComplete ? '✓' : '•'}
              accent="profile"
            />
          </div>
          {statisticsError && <InlineAlert>{statisticsError}</InlineAlert>}
        </section>

        <div className="volunteer-workspace">
          <section className="volunteer-panel" aria-labelledby="volunteer-profile-title">
            <div className="volunteer-panel__heading">
              <span className="volunteer-panel__icon" aria-hidden="true">✦</span>
              <div>
                <span className="eyebrow">{profile ? 'Your details' : 'Get started'}</span>
                <h2 id="volunteer-profile-title">
                  {profile ? 'Volunteer profile' : 'Complete your profile'}
                </h2>
              </div>
            </div>
            <p className="volunteer-panel__intro">
              Manage where you can help and how many active assignments you can take on.
            </p>

            {profileFeedback.message && (
              <InlineAlert tone={profileFeedback.tone}>{profileFeedback.message}</InlineAlert>
            )}

            {profileLoading ? (
              <div className="volunteer-panel__state">
                <LoadingIndicator label="Loading your profile" />
              </div>
            ) : profileLoadError ? (
              <div className="volunteer-profile-error">
                <InlineAlert>{profileLoadError}</InlineAlert>
                <Button variant="quiet" onClick={refreshProfile}>Try again</Button>
              </div>
            ) : (
              <>
                {profile && (
                  <div className="volunteer-profile-summary">
                    <div className="volunteer-profile-summary__status">
                      <span className={`volunteer-availability${profile.available ? ' volunteer-availability--available' : ''}`}>
                        <span aria-hidden="true">●</span>
                        {profile.available ? 'Available for assignments' : 'Unavailable for new assignments'}
                      </span>
                      <span className="volunteer-capacity">
                        {profile.activeAssignments} of {profile.maxActiveAssignments} active assignments
                      </span>
                    </div>
                    <div>
                      <span className="volunteer-profile-summary__label">Service areas</span>
                      <ul className="volunteer-area-list">
                        {profile.serviceAreas.map((area) => <li key={area}>{area}</li>)}
                      </ul>
                    </div>
                  </div>
                )}

                <form className="volunteer-profile-form" onSubmit={handleProfileSubmit} noValidate>
                  <FormField
                    id="volunteer-availability"
                    as="select"
                    label="Availability"
                    value={String(profileForm.available)}
                    error={profileFieldErrors.available}
                    onChange={(event) => updateProfileForm(
                      'available',
                      event.target.value === 'true',
                    )}
                    required
                  >
                    <option value="true">Available for new assignments</option>
                    <option value="false">Unavailable for new assignments</option>
                  </FormField>
                  <FormField
                    id="volunteer-service-areas"
                    as="textarea"
                    label="Service areas"
                    hint="Enter 1–50 areas, one per line. Each must include letters or numbers and be up to 100 characters."
                    error={profileFieldErrors.serviceAreas}
                    rows={4}
                    value={profileForm.serviceAreas}
                    onChange={(event) => updateProfileForm('serviceAreas', event.target.value)}
                    placeholder={'Northside\nRiverside'}
                    required
                  />
                  <FormField
                    id="volunteer-capacity"
                    label="Maximum active assignments"
                    type="number"
                    min={Math.max(1, profile?.activeAssignments ?? 1)}
                    max="50"
                    step="1"
                    inputMode="numeric"
                    hint={profile
                      ? `Choose 1–50, and no less than your ${profile.activeAssignments} current active assignments.`
                      : 'Choose a whole number between 1 and 50.'}
                    error={profileFieldErrors.maxActiveAssignments}
                    value={profileForm.maxActiveAssignments}
                    onChange={(event) => updateProfileForm(
                      'maxActiveAssignments',
                      event.target.value,
                    )}
                    required
                  />
                  <div className="volunteer-profile-form__actions">
                    <Button type="submit" disabled={profileSaving}>
                      {profileSaving ? (
                        <LoadingIndicator label={profile ? 'Saving profile' : 'Creating profile'} />
                      ) : (
                        <>{profile ? 'Save profile' : 'Create profile'} <span aria-hidden="true">→</span></>
                      )}
                    </Button>
                  </div>
                </form>
              </>
            )}
          </section>

          <section className="volunteer-assignments" aria-labelledby="volunteer-assignments-title">
            <div className="volunteer-assignments__heading">
              <div>
                <span className="eyebrow">Your current work</span>
                <h2 id="volunteer-assignments-title">My assigned donations</h2>
              </div>
              <Button
                variant="quiet"
                onClick={refreshDonations}
                disabled={donationsLoading}
                aria-label="Refresh assigned donations"
              >
                {donationsLoading ? <LoadingIndicator label="Refreshing" /> : 'Refresh'}
              </Button>
            </div>
            {pickupFeedback.message && (
              <InlineAlert tone={pickupFeedback.tone}>{pickupFeedback.message}</InlineAlert>
            )}
            {donationsError && <InlineAlert>{donationsError}</InlineAlert>}
            {donationsLoading ? (
              <div className="volunteer-assignments__state">
                <LoadingIndicator label="Loading your assigned donations" />
              </div>
            ) : donations.length === 0 ? (
              donationsError ? (
                <div className="volunteer-assignments__state">
                  <Button variant="quiet" onClick={refreshDonations}>Try loading again</Button>
                </div>
              ) : (
                <div className="volunteer-assignments__empty">
                  <span aria-hidden="true">❄</span>
                  <h3>No active assignments yet.</h3>
                  <p>New assignments from your community coordinator will appear here.</p>
                </div>
              )
            ) : (
              <div className="volunteer-donation-list">
                {donations.map((donation) => (
                  <DonationCard
                    key={donation.donationId}
                    donation={donation}
                    isScheduled={scheduledDonationIds.has(donation.donationId)}
                    isPickingUp={pickingUpId === donation.donationId}
                    onPickup={handlePickup}
                  />
                ))}
              </div>
            )}
          </section>
        </div>

        <section
          className="volunteer-schedule-section"
          aria-labelledby="volunteer-pickup-schedule-title"
        >
          <div className="volunteer-assignments__heading">
            <div>
              <span className="eyebrow">Planned pickups</span>
              <h2 id="volunteer-pickup-schedule-title">My pickup schedule</h2>
            </div>
            <Button
              variant="quiet"
              onClick={refreshPickupSchedules}
              disabled={pickupSchedulesLoading}
              aria-label="Refresh pickup schedule"
            >
              {pickupSchedulesLoading
                ? <LoadingIndicator label="Refreshing" />
                : 'Refresh'}
            </Button>
          </div>
          {pickupScheduleFeedback.message && (
            <InlineAlert tone={pickupScheduleFeedback.tone}>
              {pickupScheduleFeedback.message}
            </InlineAlert>
          )}
          {pickupSchedulesError && <InlineAlert>{pickupSchedulesError}</InlineAlert>}
          {pickupSchedulesLoading ? (
            <div className="volunteer-assignments__state">
              <LoadingIndicator label="Loading your pickup schedule" />
            </div>
          ) : pickupSchedules.length === 0 ? (
            pickupSchedulesError ? (
              <div className="volunteer-assignments__state">
                <Button variant="quiet" onClick={refreshPickupSchedules}>
                  Try loading again
                </Button>
              </div>
            ) : (
              <div className="volunteer-assignments__empty">
                <span aria-hidden="true">❄</span>
                <h3>No pickups are scheduled.</h3>
                <p>Scheduled pickup details will appear here when an admin books a time.</p>
              </div>
            )
          ) : (
            <div className="volunteer-schedule-list">
              {pickupSchedules.map((schedule) => (
                <PickupScheduleCard
                  key={schedule.donationId}
                  schedule={schedule}
                  isUpdating={updatingScheduleId === schedule.donationId}
                  isBusy={Boolean(updatingScheduleId)}
                  onStatusChange={handlePickupScheduleStatusChange}
                />
              ))}
            </div>
          )}
        </section>
      </div>
    </section>
  )
}
