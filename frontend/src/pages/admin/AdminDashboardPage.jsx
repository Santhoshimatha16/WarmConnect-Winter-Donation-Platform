import { useCallback, useEffect, useId, useMemo, useState } from 'react'
import AuthenticatedImage from '../../components/AuthenticatedImage.jsx'
import Button from '../../components/Button.jsx'
import FormField from '../../components/FormField.jsx'
import InlineAlert from '../../components/InlineAlert.jsx'
import LoadingIndicator from '../../components/LoadingIndicator.jsx'
import useAuth from '../../hooks/useAuth.js'
import {
  approveBeneficiaryRequest,
  assignDonationToVolunteer,
  fulfillBeneficiaryRequest,
  getAllDonations,
  getBeneficiaryRequestMatches,
  getBeneficiaryRequests,
  getDonationDetails,
  getEligibleVolunteers,
  getVolunteers,
  matchDonationToRequest,
  provisionVolunteer,
  rejectBeneficiaryRequest,
  updateDonationStatus,
  updateVolunteerProfile,
} from '../../services/adminDashboardService.js'
import { scheduleDonationPickup } from '../../services/pickupScheduleService.js'
import { getAdminStatistics } from '../../services/statisticsService.js'

const DONATION_STATUSES = [
  'AVAILABLE',
  'ASSIGNED',
  'PICKED_UP',
  'DISTRIBUTED',
  'CANCELLED',
]
const ITEM_TYPES = ['BLANKET', 'JACKET', 'SWEATER']
const REQUEST_STATUSES = ['PENDING', 'APPROVED', 'REJECTED', 'FULFILLED', 'CANCELLED']
const PICKUP_SCHEDULE_STATUSES = [
  'SCHEDULED',
  'IN_PROGRESS',
  'COMPLETED',
  'CANCELLED',
]
const ADMIN_SECTIONS = [
  { id: 'overview', label: 'Overview', icon: '▦' },
  { id: 'donations', label: 'Donations', icon: '✦' },
  { id: 'pickup-schedules', label: 'Pickup schedule', icon: '◷' },
  { id: 'volunteers', label: 'Volunteers', icon: '↗' },
  { id: 'requests', label: 'Beneficiary requests', icon: '♡' },
]

const EMPTY_PROVISION_FORM = {
  fullName: '',
  email: '',
  phone: '',
  password: '',
  serviceAreas: '',
  maxActiveAssignments: '5',
}

function getErrorMessage(error) {
  return error instanceof Error
    ? error.message
    : 'Something went wrong. Please try again.'
}

function formatDate(value) {
  if (!value) {
    return 'Not recorded'
  }
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return 'Date unavailable'
  }
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(date)
}

function getMinimumLocalDateTime() {
  const date = new Date(Date.now() + 60_000)
  date.setSeconds(0, 0)
  const pad = (value) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
    + `T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function toScheduledAt(value) {
  const date = new Date(value)
  if (
    !value ||
    Number.isNaN(date.getTime()) ||
    date.getTime() <= Date.now() ||
    date.getSeconds() !== 0 ||
    date.getMilliseconds() !== 0
  ) {
    return ''
  }
  return date.toISOString().replace(/\.\d{3}Z$/, 'Z')
}

function sortNewest(items) {
  const timestamp = (value) => {
    const time = new Date(value).getTime()
    return Number.isNaN(time) ? 0 : time
  }
  return [...items].sort((left, right) => (
    timestamp(right.createdAt) - timestamp(left.createdAt)
  ))
}

function donationTransitions(status) {
  switch (status) {
    case 'ASSIGNED':
      return [
        { value: 'AVAILABLE', label: 'Return to available' },
        { value: 'CANCELLED', label: 'Cancel donation' },
      ]
    case 'PICKED_UP':
      return [{ value: 'DISTRIBUTED', label: 'Mark distributed' }]
    case 'AVAILABLE':
      return [{ value: 'CANCELLED', label: 'Cancel donation' }]
    default:
      return []
  }
}

function parseServiceAreas(value) {
  const areas = value
    .split(/\r?\n/)
    .map((area) => area.trim())
    .filter(Boolean)

  if (areas.length < 1 || areas.length > 50) {
    return { areas, error: 'Enter between 1 and 50 service areas.' }
  }
  if (areas.some((area) => area.length > 100)) {
    return { areas, error: 'Each service area must be 100 characters or fewer.' }
  }
  if (areas.some((area) => !/[\p{L}\p{N}]/u.test(area))) {
    return { areas, error: 'Each service area must include letters or numbers.' }
  }
  return { areas, error: '' }
}

function MetricCard({ label, value, icon, accent }) {
  return (
    <article className={`admin-metric-card admin-metric-card--${accent}`}>
      <span className="admin-metric-card__icon" aria-hidden="true">{icon}</span>
      <span className="admin-metric-card__value">{value}</span>
      <span className="admin-metric-card__label">{label}</span>
    </article>
  )
}

function StatusBadge({ status }) {
  return (
    <span className={`admin-status admin-status--${status.toLowerCase()}`}>
      {status.replaceAll('_', ' ')}
    </span>
  )
}

function AdminOverview({
  donations,
  requests,
  donationLoading,
  donationError,
  requestLoading,
  requestError,
  onNavigate,
}) {
  const pendingRequests = requests.filter((request) => request.status === 'PENDING')
  const availableDonations = donations.filter((donation) => donation.status === 'AVAILABLE')

  return (
    <section className="admin-overview" aria-labelledby="admin-overview-title">
      <div className="admin-section-heading">
        <div>
          <span className="eyebrow">Community operations</span>
          <h2 id="admin-overview-title">Overview</h2>
        </div>
      </div>
      <div className="admin-overview-grid">
        <article className="admin-overview-panel">
          <div className="admin-overview-panel__heading">
            <div>
              <span className="eyebrow">Review queue</span>
              <h3>Pending beneficiary requests</h3>
            </div>
            <span className="admin-overview-panel__count">
              {requestLoading ? '—' : pendingRequests.length}
            </span>
          </div>
          {requestError && <InlineAlert>{requestError}</InlineAlert>}
          {pendingRequests.length > 0 ? (
            <ul className="admin-overview-list">
              {pendingRequests.slice(0, 4).map((request) => (
                <li key={request.requestId}>
                  <span>{request.itemType} · {request.urgency}</span>
                  <span className="admin-overview-list__id">{request.requestId}</span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="admin-muted">
              {requestLoading
                ? 'Loading request queue…'
                : requestError
                  ? 'Could not refresh the request queue.'
                  : 'There are no pending requests.'}
            </p>
          )}
          <Button variant="quiet" onClick={() => onNavigate('requests')}>
            Review requests <span aria-hidden="true">→</span>
          </Button>
        </article>
        <article className="admin-overview-panel">
          <div className="admin-overview-panel__heading">
            <div>
              <span className="eyebrow">Assignment queue</span>
              <h3>Available donations</h3>
            </div>
            <span className="admin-overview-panel__count">
              {donationLoading ? '—' : availableDonations.length}
            </span>
          </div>
          {donationError && <InlineAlert>{donationError}</InlineAlert>}
          {availableDonations.length > 0 ? (
            <ul className="admin-overview-list">
              {availableDonations.slice(0, 4).map((donation) => (
                <li key={donation.donationId}>
                  <span>{donation.itemType} · {donation.quantity} items</span>
                  <span className="admin-overview-list__id">{donation.donationId}</span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="admin-muted">
              {donationLoading
                ? 'Loading donation queue…'
                : donationError
                  ? 'Could not refresh the donation queue.'
                  : 'There are no available donations.'}
            </p>
          )}
          <Button variant="quiet" onClick={() => onNavigate('donations')}>
            Manage donations <span aria-hidden="true">→</span>
          </Button>
        </article>
      </div>
    </section>
  )
}

function DonationDetails({ donation }) {
  return (
    <dl className="admin-detail-grid">
      <div><dt>Donor</dt><dd>{donation.donorName || 'Not recorded'}</dd></div>
      <div><dt>Donor ID</dt><dd className="admin-wrap">{donation.donorId || 'Not recorded'}</dd></div>
      <div><dt>Pickup location</dt><dd>{donation.pickupLocation}</dd></div>
      <div><dt>Volunteer ID</dt><dd className="admin-wrap">{donation.volunteerId || 'Not assigned'}</dd></div>
      <div><dt>Created</dt><dd>{formatDate(donation.createdAt)}</dd></div>
    </dl>
  )
}

function DonationCard({
  donation,
  isMatched,
  matchInformationAvailable,
  detailId,
  detail,
  detailLoading,
  detailError,
  eligibleDonationId,
  eligibleVolunteers,
  eligibleLoading,
  eligibleError,
  assigningVolunteerId,
  statusUpdatingDonationId,
  onViewDetails,
  onShowEligible,
  onAssign,
  onStatusChange,
}) {
  const isExpanded = detailId === donation.donationId
  const isShowingEligible = eligibleDonationId === donation.donationId
  const transitions = donationTransitions(donation.status).filter(
    (transition) => transition.value !== 'CANCELLED' ||
      (matchInformationAvailable && !isMatched),
  )

  return (
    <article className="admin-donation-card">
      <div className="admin-record-top">
        <div className="admin-record-identity">
          <span className="admin-record-type">{donation.itemType} · {donation.quantity} items</span>
          <span className="admin-record-id">Donation ID: {donation.donationId}</span>
        </div>
        <StatusBadge status={donation.status} />
      </div>
      <dl className="admin-record-summary">
        <div><dt>Pickup location</dt><dd>{donation.pickupLocation}</dd></div>
        <div><dt>Volunteer</dt><dd className="admin-wrap">{donation.volunteerId || 'Not assigned'}</dd></div>
      </dl>
      {donation.imageAvailable && (
        <AuthenticatedImage
          path={`/donations/${encodeURIComponent(donation.donationId)}/image`}
          alt={`Photo for ${donation.itemType} donation`}
        />
      )}
      <div className="admin-record-actions">
        <Button
          variant="quiet"
          onClick={() => onViewDetails(donation.donationId)}
          disabled={detailLoading}
          aria-expanded={isExpanded}
        >
          {isExpanded ? 'Hide details' : 'View details'}
        </Button>
        {donation.status === 'AVAILABLE' && (
          <Button
            variant="quiet"
            onClick={() => onShowEligible(donation)}
            disabled={eligibleLoading}
          >
            {isShowingEligible ? 'Hide eligible volunteers' : 'Assign volunteer'}
          </Button>
        )}
        {transitions.map((transition) => (
          <Button
            key={transition.value}
            variant="quiet"
            className={transition.value === 'CANCELLED' ? 'button--danger' : ''}
            onClick={() => onStatusChange(donation, transition.value)}
            disabled={Boolean(statusUpdatingDonationId)}
          >
            {statusUpdatingDonationId === donation.donationId
              ? <LoadingIndicator label="Updating donation" />
              : transition.label}
          </Button>
        ))}
      </div>
      {isExpanded && (
        <div className="admin-card-expansion">
          {detailLoading ? (
            <LoadingIndicator label="Loading donation details" />
          ) : detailError ? (
            <InlineAlert>{detailError}</InlineAlert>
          ) : detail ? (
            <DonationDetails donation={detail} />
          ) : null}
        </div>
      )}
      {isShowingEligible && (
        <div className="admin-card-expansion">
          {eligibleLoading ? (
            <LoadingIndicator label="Finding eligible volunteers" />
          ) : eligibleError ? (
            <InlineAlert>{eligibleError}</InlineAlert>
          ) : eligibleVolunteers.length === 0 ? (
            <p className="admin-muted">No eligible volunteers serve this pickup location.</p>
          ) : (
            <div className="admin-eligible-list">
              {eligibleVolunteers.map((volunteer) => (
                <article className="admin-eligible-card" key={volunteer.volunteerId}>
                  <div>
                    <strong className="admin-wrap">{volunteer.volunteerId}</strong>
                    <span>{volunteer.activeAssignments} of {volunteer.maxActiveAssignments} active</span>
                    <span>Areas: {volunteer.serviceAreas.join(', ')}</span>
                  </div>
                  <Button
                    onClick={() => onAssign(donation, volunteer)}
                    disabled={Boolean(assigningVolunteerId)}
                  >
                    {assigningVolunteerId === volunteer.volunteerId
                      ? <LoadingIndicator label="Assigning" />
                      : 'Assign'}
                  </Button>
                </article>
              ))}
            </div>
          )}
        </div>
      )}
    </article>
  )
}

function DonationManagement({
  donations,
  matchedDonationIds,
  matchInformationAvailable,
  loading,
  error,
  onRefreshAll,
  onRefreshDonations,
}) {
  const [search, setSearch] = useState('')
  const [itemFilter, setItemFilter] = useState('')
  const [statusFilter, setStatusFilter] = useState('')
  const [notice, setNotice] = useState({ message: '', tone: 'error' })
  const [detailId, setDetailId] = useState('')
  const [detail, setDetail] = useState(null)
  const [detailLoading, setDetailLoading] = useState(false)
  const [detailError, setDetailError] = useState('')
  const [eligibleDonationId, setEligibleDonationId] = useState('')
  const [eligibleVolunteers, setEligibleVolunteers] = useState([])
  const [eligibleLoading, setEligibleLoading] = useState(false)
  const [eligibleError, setEligibleError] = useState('')
  const [assigningVolunteerId, setAssigningVolunteerId] = useState('')
  const [statusUpdatingDonationId, setStatusUpdatingDonationId] = useState('')

  const filteredDonations = useMemo(() => {
    const query = search.trim().toLowerCase()
    return donations.filter((donation) => {
      const matchesItem = !itemFilter || donation.itemType === itemFilter
      const matchesStatus = !statusFilter || donation.status === statusFilter
      const searchable = [
        donation.donationId,
        donation.donorName,
        donation.pickupLocation,
        donation.volunteerId,
      ].filter(Boolean).join(' ').toLowerCase()
      return matchesItem && matchesStatus && (!query || searchable.includes(query))
    })
  }, [donations, itemFilter, search, statusFilter])

  async function handleViewDetails(donationId) {
    if (detailId === donationId && !detailLoading) {
      setDetailId('')
      setDetail(null)
      setDetailError('')
      return
    }

    setDetailId(donationId)
    setDetail(null)
    setDetailError('')
    setDetailLoading(true)
    try {
      const result = await getDonationDetails(donationId)
      setDetail(result)
    } catch (requestError) {
      setDetailError(getErrorMessage(requestError))
    } finally {
      setDetailLoading(false)
    }
  }

  async function handleShowEligible(donation) {
    if (eligibleDonationId === donation.donationId) {
      setEligibleDonationId('')
      setEligibleVolunteers([])
      setEligibleError('')
      return
    }

    setEligibleDonationId(donation.donationId)
    setEligibleVolunteers([])
    setEligibleError('')
    setEligibleLoading(true)
    try {
      const result = await getEligibleVolunteers(donation.pickupLocation)
      setEligibleVolunteers(result)
    } catch (requestError) {
      setEligibleError(getErrorMessage(requestError))
    } finally {
      setEligibleLoading(false)
    }
  }

  async function handleAssign(donation, volunteer) {
    const confirmed = window.confirm(
      `Assign donation ${donation.donationId} to volunteer ${volunteer.volunteerId}?`,
    )
    if (!confirmed) {
      return
    }

    setNotice({ message: '', tone: 'error' })
    setAssigningVolunteerId(volunteer.volunteerId)
    try {
      await assignDonationToVolunteer(donation.donationId, volunteer.volunteerId)
      setNotice({ message: 'Volunteer assignment completed.', tone: 'success' })
      setEligibleDonationId('')
      setEligibleVolunteers([])
      setDetailId('')
      setDetail(null)
      await onRefreshAll()
    } catch (requestError) {
      setNotice({ message: getErrorMessage(requestError), tone: 'error' })
    } finally {
      setAssigningVolunteerId('')
    }
  }

  async function handleStatusChange(donation, nextStatus) {
    if (statusUpdatingDonationId) {
      return
    }
    if (
      !donationTransitions(donation.status).some((item) => item.value === nextStatus) ||
      (nextStatus === 'CANCELLED' &&
        (!matchInformationAvailable || matchedDonationIds.has(donation.donationId)))
    ) {
      return
    }
    const confirmed = window.confirm(
      `Change donation ${donation.donationId} from ${donation.status} to ${nextStatus}?`,
    )
    if (!confirmed) {
      return
    }

    setNotice({ message: '', tone: 'error' })
    setStatusUpdatingDonationId(donation.donationId)
    try {
      await updateDonationStatus(donation.donationId, nextStatus)
      setNotice({ message: `Donation status changed to ${nextStatus}.`, tone: 'success' })
      setDetailId('')
      setDetail(null)
      await onRefreshAll()
    } catch (requestError) {
      setNotice({ message: getErrorMessage(requestError), tone: 'error' })
    } finally {
      setStatusUpdatingDonationId('')
    }
  }

  return (
    <section className="admin-section" aria-labelledby="admin-donations-title">
      <div className="admin-section-heading">
        <div>
          <span className="eyebrow">Donation operations</span>
          <h2 id="admin-donations-title">Donations</h2>
        </div>
        <Button variant="quiet" onClick={onRefreshDonations} disabled={loading}>
          {loading ? <LoadingIndicator label="Refreshing" /> : 'Refresh'}
        </Button>
      </div>
      {notice.message && <InlineAlert tone={notice.tone}>{notice.message}</InlineAlert>}
      {error && <InlineAlert>{error}</InlineAlert>}
      <div className="admin-filters">
        <FormField
          id="admin-donation-search"
          label="Search donations"
          type="search"
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          placeholder="ID, donor, location or volunteer"
        />
        <FormField
          id="admin-donation-item-filter"
          as="select"
          label="Item type"
          value={itemFilter}
          onChange={(event) => setItemFilter(event.target.value)}
        >
          <option value="">All items</option>
          {ITEM_TYPES.map((itemType) => <option key={itemType} value={itemType}>{itemType}</option>)}
        </FormField>
        <FormField
          id="admin-donation-status-filter"
          as="select"
          label="Status"
          value={statusFilter}
          onChange={(event) => setStatusFilter(event.target.value)}
        >
          <option value="">All statuses</option>
          {DONATION_STATUSES.map((status) => <option key={status} value={status}>{status}</option>)}
        </FormField>
      </div>
      {loading ? (
        <div className="admin-empty-state"><LoadingIndicator label="Loading donations" /></div>
      ) : donations.length === 0 && error ? (
        <div className="admin-empty-state">
          <Button variant="quiet" onClick={onRefreshDonations}>Retry loading donations</Button>
        </div>
      ) : donations.length === 0 ? (
        <div className="admin-empty-state"><p>No donations have been recorded.</p></div>
      ) : filteredDonations.length === 0 ? (
        <div className="admin-empty-state"><p>No donations match these filters.</p></div>
      ) : (
        <div className="admin-record-list">
          {filteredDonations.map((donation) => (
            <DonationCard
              key={donation.donationId}
              donation={donation}
              isMatched={matchedDonationIds.has(donation.donationId)}
              matchInformationAvailable={matchInformationAvailable}
              detailId={detailId}
              detail={detail}
              detailLoading={detailLoading}
              detailError={detailError}
              eligibleDonationId={eligibleDonationId}
              eligibleVolunteers={eligibleVolunteers}
              eligibleLoading={eligibleLoading}
              eligibleError={eligibleError}
              assigningVolunteerId={assigningVolunteerId}
              statusUpdatingDonationId={statusUpdatingDonationId}
              onViewDetails={handleViewDetails}
              onShowEligible={handleShowEligible}
              onAssign={handleAssign}
              onStatusChange={handleStatusChange}
            />
          ))}
        </div>
      )}
    </section>
  )
}

function PickupScheduleForm({ donation, saving, onSchedule }) {
  const fieldId = useId()
  const [scheduledAt, setScheduledAt] = useState('')
  const [validationError, setValidationError] = useState('')

  async function submit(event) {
    event.preventDefault()
    const isoScheduledAt = toScheduledAt(scheduledAt)
    if (!isoScheduledAt) {
      setValidationError('Choose a future date and time at whole-minute precision.')
      return
    }

    if (!window.confirm(
      `Schedule donation ${donation.donationId} for ${formatDate(isoScheduledAt)}?`,
    )) {
      return
    }

    setValidationError('')
    const scheduled = await onSchedule(donation, isoScheduledAt)
    if (scheduled) {
      setScheduledAt('')
    }
  }

  return (
    <form className="admin-pickup-form" onSubmit={submit} noValidate>
      <FormField
        id={fieldId}
        label="Pickup date and time"
        type="datetime-local"
        min={getMinimumLocalDateTime()}
        value={scheduledAt}
        error={validationError}
        hint="Choose your local time; it will be stored as an offset-aware UTC instant. Each booking reserves one hour."
        onChange={(event) => {
          setScheduledAt(event.target.value)
          setValidationError('')
        }}
        required
      />
      <Button type="submit" disabled={saving || !scheduledAt}>
        {saving
          ? <LoadingIndicator label="Scheduling pickup" />
          : 'Schedule pickup'}
      </Button>
    </form>
  )
}

function PickupScheduleBadge({ status }) {
  return (
    <span className={`admin-pickup-schedule-status admin-pickup-schedule-status--${status.toLowerCase()}`}>
      {status.replaceAll('_', ' ')}
    </span>
  )
}

function PickupScheduleManagement({
  donations,
  matchedDonationIds,
  matchInformationAvailable,
  loading,
  error,
  onRefreshDonations,
  onDonationUpdated,
}) {
  const [notice, setNotice] = useState({ message: '', tone: 'error' })
  const [actionDonationId, setActionDonationId] = useState('')

  const eligibleDonations = useMemo(
    () => donations.filter((donation) => (
      donation.status === 'ASSIGNED' &&
      (!donation.pickupScheduledAt ||
        donation.pickupScheduleStatus === 'CANCELLED')
    )),
    [donations],
  )
  const scheduledDonations = useMemo(
    () => donations
      .filter((donation) => (
        donation.pickupScheduledAt &&
        PICKUP_SCHEDULE_STATUSES.includes(donation.pickupScheduleStatus)
      ))
      .sort((left, right) => (
        new Date(left.pickupScheduledAt).getTime() -
        new Date(right.pickupScheduledAt).getTime()
      )),
    [donations],
  )

  async function handleSchedule(donation, scheduledAt) {
    setActionDonationId(donation.donationId)
    setNotice({ message: '', tone: 'error' })
    try {
      const result = await scheduleDonationPickup(donation.donationId, scheduledAt)
      onDonationUpdated(result)
      setNotice({
        message: `Pickup scheduled for donation ${donation.donationId}.`,
        tone: 'success',
      })
      await onRefreshDonations()
      return true
    } catch (requestError) {
      const message = getErrorMessage(requestError)
      setNotice({
        message: requestError.status === 409
          ? `Schedule conflict: ${message}`
          : message,
        tone: 'error',
      })
      return false
    } finally {
      setActionDonationId('')
    }
  }

  async function handleScheduleCancellation(donation, nextDonationStatus) {
    if (
      actionDonationId ||
      donation.status !== 'ASSIGNED' ||
      !['SCHEDULED', 'IN_PROGRESS'].includes(donation.pickupScheduleStatus)
    ) {
      return
    }
    if (
      nextDonationStatus === 'CANCELLED' &&
      (!matchInformationAvailable || matchedDonationIds.has(donation.donationId))
    ) {
      return
    }

    const actionText = nextDonationStatus === 'AVAILABLE'
      ? 'cancel the pickup schedule and return the donation to available'
      : 'cancel the donation and its pickup schedule'
    if (!window.confirm(`Are you sure you want to ${actionText}?`)) {
      return
    }

    setActionDonationId(donation.donationId)
    setNotice({ message: '', tone: 'error' })
    try {
      const result = await updateDonationStatus(
        donation.donationId,
        nextDonationStatus,
      )
      onDonationUpdated(result)
      setNotice({
        message: nextDonationStatus === 'AVAILABLE'
          ? 'Pickup schedule cancelled; donation returned to available.'
          : 'Donation and pickup schedule cancelled.',
        tone: 'success',
      })
      await onRefreshDonations()
    } catch (requestError) {
      const message = getErrorMessage(requestError)
      setNotice({
        message: requestError.status === 409
          ? `The schedule could not be cancelled: ${message}`
          : message,
        tone: 'error',
      })
    } finally {
      setActionDonationId('')
    }
  }

  return (
    <section className="admin-section" aria-labelledby="admin-pickup-schedules-title">
      <div className="admin-section-heading">
        <div>
          <span className="eyebrow">Pickup coordination</span>
          <h2 id="admin-pickup-schedules-title">Pickup schedule</h2>
        </div>
        <Button
          variant="quiet"
          onClick={onRefreshDonations}
          disabled={loading}
          aria-label="Refresh pickup schedules"
        >
          {loading ? <LoadingIndicator label="Refreshing" /> : 'Refresh'}
        </Button>
      </div>
      <p className="admin-muted">
        Schedule assigned donations in one-hour windows. Existing schedules are read from the admin donation list.
      </p>
      {notice.message && <InlineAlert tone={notice.tone}>{notice.message}</InlineAlert>}
      {error && <InlineAlert>{error}</InlineAlert>}

      <section className="admin-pickup-group" aria-labelledby="admin-pickup-queue-title">
        <div className="admin-subpanel__heading">
          <div>
            <span className="eyebrow">Ready to schedule</span>
            <h3 id="admin-pickup-queue-title">Assigned donations</h3>
          </div>
          <span className="admin-count">{loading ? '—' : eligibleDonations.length}</span>
        </div>
        {loading ? (
          <div className="admin-empty-state"><LoadingIndicator label="Loading assigned donations" /></div>
        ) : donations.length === 0 && error ? (
          <div className="admin-empty-state">
            <Button variant="quiet" onClick={onRefreshDonations}>Retry loading donations</Button>
          </div>
        ) : eligibleDonations.length === 0 ? (
          <div className="admin-empty-state">
            <p>No assigned donations are currently available to schedule.</p>
          </div>
        ) : (
          <div className="admin-pickup-list">
            {eligibleDonations.map((donation) => (
              <article className="admin-pickup-card" key={donation.donationId}>
                <div className="admin-record-top">
                  <div className="admin-record-identity">
                    <span className="admin-record-type">
                      {donation.itemType} · {donation.quantity} items
                    </span>
                    <span className="admin-record-id">
                      Donation ID: {donation.donationId}
                    </span>
                  </div>
                  <StatusBadge status={donation.status} />
                </div>
                <dl className="admin-record-summary">
                  <div><dt>Pickup location</dt><dd>{donation.pickupLocation}</dd></div>
                  <div>
                    <dt>Assigned volunteer</dt>
                    <dd className="admin-wrap">{donation.volunteerId || 'Not assigned'}</dd>
                  </div>
                </dl>
                <PickupScheduleForm
                  donation={donation}
                  saving={actionDonationId === donation.donationId}
                  onSchedule={handleSchedule}
                />
              </article>
            ))}
          </div>
        )}
      </section>

      <section className="admin-pickup-group" aria-labelledby="admin-existing-pickups-title">
        <div className="admin-subpanel__heading">
          <div>
            <span className="eyebrow">Scheduled and past</span>
            <h3 id="admin-existing-pickups-title">Existing schedules</h3>
          </div>
          <span className="admin-count">{loading ? '—' : scheduledDonations.length}</span>
        </div>
        {loading ? (
          <div className="admin-empty-state"><LoadingIndicator label="Loading schedules" /></div>
        ) : scheduledDonations.length === 0 ? (
          <div className="admin-empty-state"><p>No pickup schedules have been created.</p></div>
        ) : (
          <div className="admin-pickup-list">
            {scheduledDonations.map((donation) => {
              const canCancelDonation = matchInformationAvailable &&
                !matchedDonationIds.has(donation.donationId)
              const canManageSchedule = donation.status === 'ASSIGNED' &&
                ['SCHEDULED', 'IN_PROGRESS'].includes(donation.pickupScheduleStatus)
              return (
                <article className="admin-pickup-card" key={donation.donationId}>
                  <div className="admin-record-top">
                    <div className="admin-record-identity">
                      <span className="admin-record-type">
                        {donation.itemType} · {donation.quantity} items
                      </span>
                      <span className="admin-record-id">
                        Donation ID: {donation.donationId}
                      </span>
                    </div>
                    <PickupScheduleBadge status={donation.pickupScheduleStatus} />
                  </div>
                  <dl className="admin-record-summary">
                    <div>
                      <dt>Scheduled pickup</dt>
                      <dd>{formatDate(donation.pickupScheduledAt)}</dd>
                    </div>
                    <div>
                      <dt>Pickup location</dt>
                      <dd>{donation.pickupLocation}</dd>
                    </div>
                    <div>
                      <dt>Assigned volunteer</dt>
                      <dd className="admin-wrap">{donation.volunteerId || 'Not assigned'}</dd>
                    </div>
                    <div>
                      <dt>Donation status</dt>
                      <dd>{donation.status.replaceAll('_', ' ')}</dd>
                    </div>
                  </dl>
                  {canManageSchedule && (
                    <div className="admin-record-actions">
                      <Button
                        variant="quiet"
                        onClick={() => handleScheduleCancellation(donation, 'AVAILABLE')}
                        disabled={Boolean(actionDonationId)}
                      >
                        {actionDonationId === donation.donationId
                          ? <LoadingIndicator label="Cancelling schedule" />
                          : 'Cancel schedule & return donation'}
                      </Button>
                      {canCancelDonation && (
                        <Button
                          variant="quiet"
                          className="button--danger"
                          onClick={() => handleScheduleCancellation(donation, 'CANCELLED')}
                          disabled={Boolean(actionDonationId)}
                        >
                          Cancel donation
                        </Button>
                      )}
                    </div>
                  )}
                </article>
              )
            })}
          </div>
        )}
      </section>
    </section>
  )
}

function VolunteerProfileEditor({ volunteer, onCancel, onSave, saving }) {
  const [available, setAvailable] = useState(volunteer.available)
  const [serviceAreasText, setServiceAreasText] = useState(volunteer.serviceAreas.join('\n'))
  const [capacityText, setCapacityText] = useState(String(volunteer.maxActiveAssignments))
  const [errors, setErrors] = useState({})

  function submit(event) {
    event.preventDefault()
    const nextErrors = {}
    const { areas, error } = parseServiceAreas(serviceAreasText)
    if (error) {
      nextErrors.serviceAreas = error
    }
    const capacity = Number(capacityText)
    if (!/^\d+$/.test(capacityText) || capacity < 1 || capacity > 50) {
      nextErrors.maxActiveAssignments = 'Enter a whole number between 1 and 50.'
    } else if (capacity < volunteer.activeAssignments) {
      nextErrors.maxActiveAssignments =
        'Capacity cannot be lower than current active assignments.'
    }
    setErrors(nextErrors)
    if (Object.keys(nextErrors).length > 0) {
      return
    }
    onSave(volunteer.volunteerId, {
      available,
      serviceAreas: areas,
      maxActiveAssignments: capacity,
    })
  }

  return (
    <form className="admin-inline-form" onSubmit={submit} noValidate>
      <FormField
        id={`volunteer-${volunteer.volunteerId}-available`}
        as="select"
        label="Availability"
        value={String(available)}
        onChange={(event) => setAvailable(event.target.value === 'true')}
      >
        <option value="true">Available</option>
        <option value="false">Unavailable</option>
      </FormField>
      <FormField
        id={`volunteer-${volunteer.volunteerId}-areas`}
        as="textarea"
        label="Service areas (one per line)"
        rows={3}
        value={serviceAreasText}
        error={errors.serviceAreas}
        onChange={(event) => setServiceAreasText(event.target.value)}
        required
      />
      <FormField
        id={`volunteer-${volunteer.volunteerId}-capacity`}
        label="Maximum active assignments"
        type="number"
        min={Math.max(1, volunteer.activeAssignments)}
        max="50"
        step="1"
        value={capacityText}
        error={errors.maxActiveAssignments}
        onChange={(event) => setCapacityText(event.target.value)}
        required
      />
      <div className="admin-inline-form__actions">
        <Button type="submit" disabled={saving}>
          {saving ? <LoadingIndicator label="Saving profile" /> : 'Save profile'}
        </Button>
        <Button variant="quiet" onClick={onCancel} disabled={saving}>Cancel</Button>
      </div>
    </form>
  )
}

function validateProvisionForm(form) {
  const errors = {}
  const fullName = form.fullName.trim()
  const email = form.email.trim()
  const phone = form.phone.trim()
  const passwordBytes = new TextEncoder().encode(form.password).length
  const { areas, error: areaError } = parseServiceAreas(form.serviceAreas)
  const capacityText = form.maxActiveAssignments.trim()
  const capacity = Number(capacityText)

  if (!fullName || fullName.length > 100) {
    errors.fullName = 'Enter a name of up to 100 characters.'
  }
  if (
    !email ||
    email.length > 254 ||
    !/^[^\s@]+@[^\s@]+$/.test(email)
  ) {
    errors.email = 'Enter a valid email address up to 254 characters.'
  }
  if (!/^\+?[1-9][0-9]{7,14}$/.test(phone)) {
    errors.phone = 'Use an international phone number with 8–15 digits.'
  }
  const passwordChars = Array.from(form.password)
  const hasUppercase = passwordChars.some((character) => /\p{Uppercase}/u.test(character))
  const hasLowercase = passwordChars.some((character) => /\p{Lowercase}/u.test(character))
  const hasDigit = passwordChars.some((character) => /\p{Nd}/u.test(character))
  const hasSpecial = passwordChars.some((character) => /[^\p{L}\p{Nd}]/u.test(character))
  if (
    form.password.length < 12 ||
    form.password.length > 72 ||
    passwordBytes > 72 ||
    !hasUppercase ||
    !hasLowercase ||
    !hasDigit ||
    !hasSpecial
  ) {
    errors.password =
      'Use 12–72 characters with uppercase, lowercase, a number, and a special character.'
  }
  if (areaError) {
    errors.serviceAreas = areaError
  }
  if (!/^\d+$/.test(capacityText) || capacity < 1 || capacity > 50) {
    errors.maxActiveAssignments = 'Enter a whole number between 1 and 50.'
  }

  return {
    errors,
    request: {
      fullName,
      email,
      phone,
      password: form.password,
      serviceAreas: areas,
      maxActiveAssignments: capacity,
    },
  }
}

function VolunteerManagement({ volunteers, loading, error, onRefreshAll, onRefreshVolunteers }) {
  const [provisionForm, setProvisionForm] = useState(EMPTY_PROVISION_FORM)
  const [provisionErrors, setProvisionErrors] = useState({})
  const [provisionLoading, setProvisionLoading] = useState(false)
  const [provisionNotice, setProvisionNotice] = useState({ message: '', tone: 'error' })
  const [editingVolunteerId, setEditingVolunteerId] = useState('')
  const [updatingVolunteerId, setUpdatingVolunteerId] = useState('')
  const [profileNotice, setProfileNotice] = useState({ message: '', tone: 'error' })
  const [discoveryLocation, setDiscoveryLocation] = useState('')
  const [discoveryResults, setDiscoveryResults] = useState([])
  const [discoveryLoading, setDiscoveryLoading] = useState(false)
  const [discoveryError, setDiscoveryError] = useState('')
  const [discoveryComplete, setDiscoveryComplete] = useState(false)

  function updateProvisionForm(field, value) {
    setProvisionForm((current) => ({ ...current, [field]: value }))
    setProvisionErrors((current) => ({ ...current, [field]: '' }))
    setProvisionNotice({ message: '', tone: 'error' })
  }

  async function handleProvision(event) {
    event.preventDefault()
    setProvisionNotice({ message: '', tone: 'error' })
    const { errors, request } = validateProvisionForm(provisionForm)
    setProvisionErrors(errors)
    if (Object.keys(errors).length > 0) {
      return
    }
    if (!window.confirm(`Provision a volunteer account for ${request.email}?`)) {
      return
    }

    setProvisionLoading(true)
    try {
      const result = await provisionVolunteer(request)
      setProvisionForm(EMPTY_PROVISION_FORM)
      setProvisionErrors({})
      setProvisionNotice({
        message: `Volunteer account provisioned. Volunteer ID: ${result.volunteerId}`,
        tone: 'success',
      })
      await onRefreshAll()
    } catch (requestError) {
      setProvisionNotice({ message: getErrorMessage(requestError), tone: 'error' })
    } finally {
      setProvisionLoading(false)
    }
  }

  async function handleProfileSave(volunteerId, profile) {
    const confirmed = window.confirm(`Save profile changes for volunteer ${volunteerId}?`)
    if (!confirmed) {
      return
    }
    setProfileNotice({ message: '', tone: 'error' })
    setUpdatingVolunteerId(volunteerId)
    try {
      await updateVolunteerProfile(volunteerId, profile)
      setProfileNotice({ message: 'Volunteer profile updated.', tone: 'success' })
      setEditingVolunteerId('')
      await onRefreshAll()
    } catch (requestError) {
      setProfileNotice({ message: getErrorMessage(requestError), tone: 'error' })
    } finally {
      setUpdatingVolunteerId('')
    }
  }

  async function handleVolunteerDiscovery(event) {
    event.preventDefault()
    const pickupLocation = discoveryLocation.trim()
    setDiscoveryError('')
    setDiscoveryComplete(false)
    setDiscoveryResults([])
    if (
      !pickupLocation ||
      pickupLocation.length > 500 ||
      !/[\p{L}\p{N}]/u.test(pickupLocation)
    ) {
      setDiscoveryError('Enter a valid pickup location of up to 500 characters.')
      return
    }

    setDiscoveryLoading(true)
    try {
      setDiscoveryResults(await getEligibleVolunteers(pickupLocation))
      setDiscoveryComplete(true)
    } catch (requestError) {
      setDiscoveryError(getErrorMessage(requestError))
    } finally {
      setDiscoveryLoading(false)
    }
  }

  return (
    <section className="admin-section" aria-labelledby="admin-volunteers-title">
      <div className="admin-section-heading">
        <div>
          <span className="eyebrow">Volunteer operations</span>
          <h2 id="admin-volunteers-title">Volunteers</h2>
        </div>
        <Button variant="quiet" onClick={onRefreshVolunteers} disabled={loading}>
          {loading ? <LoadingIndicator label="Refreshing" /> : 'Refresh'}
        </Button>
      </div>
      {provisionNotice.message && (
        <InlineAlert tone={provisionNotice.tone}>{provisionNotice.message}</InlineAlert>
      )}
      {profileNotice.message && (
        <InlineAlert tone={profileNotice.tone}>{profileNotice.message}</InlineAlert>
      )}
      <section className="admin-subpanel admin-location-discovery" aria-labelledby="admin-location-discovery-title">
        <div className="admin-subpanel__heading">
          <div>
            <span className="eyebrow">Location matching</span>
            <h3 id="admin-location-discovery-title">Find eligible volunteers</h3>
          </div>
        </div>
        <p className="admin-muted">
          Search using a pickup address or area. Results are suggestions only; this does not assign a volunteer.
        </p>
        <form className="admin-location-discovery__form" onSubmit={handleVolunteerDiscovery}>
          <FormField
            id="volunteer-discovery-location"
            label="Pickup location"
            maxLength={500}
            value={discoveryLocation}
            onChange={(event) => {
              setDiscoveryLocation(event.target.value)
              setDiscoveryError('')
            }}
            required
          />
          <Button type="submit" disabled={discoveryLoading}>
            {discoveryLoading
              ? <LoadingIndicator label="Finding volunteers" />
              : 'Find volunteers'}
          </Button>
        </form>
        {discoveryError && <InlineAlert>{discoveryError}</InlineAlert>}
        {discoveryComplete && discoveryResults.length === 0 && (
          <p className="admin-empty-state">
            No suitable available volunteers were found for this location.
          </p>
        )}
        {discoveryResults.length > 0 && (
          <div className="admin-eligible-list" aria-live="polite">
            {discoveryResults.map((volunteer) => (
              <article className="admin-eligible-card" key={volunteer.volunteerId}>
                <div>
                  <strong className="admin-wrap">{volunteer.volunteerId}</strong>
                  <span>{volunteer.activeAssignments} of {volunteer.maxActiveAssignments} active assignments</span>
                  <span>Service areas: {volunteer.serviceAreas.join(', ')}</span>
                </div>
              </article>
            ))}
          </div>
        )}
      </section>
      <div className="admin-volunteer-layout">
        <section className="admin-subpanel" aria-labelledby="admin-provision-title">
          <span className="eyebrow">Secure account setup</span>
          <h3 id="admin-provision-title">Provision a volunteer</h3>
          <p className="admin-muted">
            Passwords are sent only to the backend for hashing and are never displayed after submission.
          </p>
          <form className="admin-provision-form" onSubmit={handleProvision} noValidate>
            <FormField
              id="provision-full-name"
              label="Full name"
              maxLength={100}
              autoComplete="name"
              value={provisionForm.fullName}
              error={provisionErrors.fullName}
              onChange={(event) => updateProvisionForm('fullName', event.target.value)}
              required
            />
            <FormField
              id="provision-email"
              label="Email"
              type="email"
              maxLength={254}
              autoComplete="email"
              value={provisionForm.email}
              error={provisionErrors.email}
              onChange={(event) => updateProvisionForm('email', event.target.value)}
              required
            />
            <FormField
              id="provision-phone"
              label="Phone"
              type="tel"
              autoComplete="tel"
              placeholder="+919876543210"
              value={provisionForm.phone}
              error={provisionErrors.phone}
              onChange={(event) => updateProvisionForm('phone', event.target.value)}
              required
            />
            <FormField
              id="provision-password"
              label="Temporary password"
              type="password"
              autoComplete="new-password"
              maxLength={72}
              value={provisionForm.password}
              error={provisionErrors.password}
              hint="At least 12 characters with uppercase, lowercase, numeric and special characters."
              onChange={(event) => updateProvisionForm('password', event.target.value)}
              required
            />
            <FormField
              id="provision-areas"
              as="textarea"
              label="Service areas (one per line)"
              rows={3}
              value={provisionForm.serviceAreas}
              error={provisionErrors.serviceAreas}
              onChange={(event) => updateProvisionForm('serviceAreas', event.target.value)}
              required
            />
            <FormField
              id="provision-capacity"
              label="Maximum active assignments"
              type="number"
              min="1"
              max="50"
              step="1"
              value={provisionForm.maxActiveAssignments}
              error={provisionErrors.maxActiveAssignments}
              onChange={(event) => updateProvisionForm(
                'maxActiveAssignments',
                event.target.value,
              )}
              required
            />
            <Button type="submit" disabled={provisionLoading}>
              {provisionLoading
                ? <LoadingIndicator label="Provisioning volunteer" />
                : 'Provision volunteer'}
            </Button>
          </form>
        </section>

        <section className="admin-subpanel" aria-labelledby="admin-volunteer-list-title">
          <div className="admin-subpanel__heading">
            <div>
              <span className="eyebrow">Volunteer profiles</span>
              <h3 id="admin-volunteer-list-title">Team capacity</h3>
            </div>
            <span className="admin-count">{volunteers.length}</span>
          </div>
          {error && <InlineAlert>{error}</InlineAlert>}
          {loading ? (
            <div className="admin-empty-state"><LoadingIndicator label="Loading volunteers" /></div>
          ) : volunteers.length === 0 && error ? (
            <div className="admin-empty-state">
              <Button variant="quiet" onClick={onRefreshVolunteers}>Retry loading volunteers</Button>
            </div>
          ) : volunteers.length === 0 ? (
            <div className="admin-empty-state"><p>No volunteer profiles are available.</p></div>
          ) : (
            <div className="admin-record-list">
              {volunteers.map((volunteer) => (
                <article className="admin-volunteer-card" key={volunteer.volunteerId}>
                  <div className="admin-record-top">
                    <div className="admin-record-identity">
                      <span className="admin-record-type admin-wrap">{volunteer.volunteerId}</span>
                      <span className={`admin-volunteer-availability${volunteer.available
                        ? ' admin-volunteer-availability--available'
                        : ''}`}
                      >
                        {volunteer.available ? 'Available' : 'Unavailable'}
                      </span>
                    </div>
                    <span className="admin-capacity">
                      {volunteer.activeAssignments}/{volunteer.maxActiveAssignments}
                      <small>active assignments</small>
                    </span>
                  </div>
                  <div className="admin-volunteer-areas">
                    <span>Service areas</span>
                    <p>{volunteer.serviceAreas.length > 0
                      ? volunteer.serviceAreas.join(', ')
                      : 'No service areas recorded'}</p>
                  </div>
                  {editingVolunteerId === volunteer.volunteerId ? (
                    <VolunteerProfileEditor
                      key={volunteer.volunteerId}
                      volunteer={volunteer}
                      saving={updatingVolunteerId === volunteer.volunteerId}
                      onSave={handleProfileSave}
                      onCancel={() => setEditingVolunteerId('')}
                    />
                  ) : (
                    <div className="admin-record-actions">
                      <Button
                        variant="quiet"
                        onClick={() => {
                          setProfileNotice({ message: '', tone: 'error' })
                          setEditingVolunteerId(volunteer.volunteerId)
                        }}
                      >
                        Edit profile
                      </Button>
                    </div>
                  )}
                </article>
              ))}
            </div>
          )}
        </section>
      </div>
    </section>
  )
}

function BeneficiaryRequestDetails({ request }) {
  return (
    <dl className="admin-detail-grid">
      <div><dt>Beneficiary ID</dt><dd className="admin-wrap">{request.beneficiaryId}</dd></div>
      <div><dt>Delivery location</dt><dd>{request.deliveryLocation}</dd></div>
      <div><dt>Updated</dt><dd>{formatDate(request.updatedAt)}</dd></div>
      <div><dt>Reviewed by</dt><dd className="admin-wrap">{request.reviewedBy || 'Not reviewed'}</dd></div>
      <div><dt>Reviewed at</dt><dd>{formatDate(request.reviewedAt)}</dd></div>
      {request.rejectionReason && (
        <div><dt>Rejection reason</dt><dd>{request.rejectionReason}</dd></div>
      )}
      {request.matchedDonationId && (
        <div><dt>Matched donation</dt><dd className="admin-wrap">{request.matchedDonationId}</dd></div>
      )}
      <div><dt>Fulfilled by</dt><dd className="admin-wrap">{request.fulfilledBy || 'Not fulfilled'}</dd></div>
      <div><dt>Fulfilled at</dt><dd>{formatDate(request.fulfilledAt)}</dd></div>
    </dl>
  )
}

function BeneficiaryRequestCard({
  request,
  matchedDonation,
  isExpanded,
  rejecting,
  rejectionReason,
  rejectionError,
  matching,
  candidates,
  matchesLoading,
  matchesError,
  actionLoading,
  actionBusy,
  notice,
  onCancelReject,
  onToggleDetails,
  onApprove,
  onBeginReject,
  onRejectionReasonChange,
  onReject,
  onLoadMatches,
  onMatch,
  onFulfill,
}) {
  const canReview = request.status === 'PENDING'
  const canFindMatches = request.status === 'APPROVED' && !request.matchedDonationId
  const canFulfill = request.status === 'APPROVED' &&
    Boolean(request.matchedDonationId) &&
    matchedDonation?.status === 'DISTRIBUTED'
  const showFulfillmentWait = request.status === 'APPROVED' &&
    Boolean(request.matchedDonationId) &&
    matchedDonation?.status !== 'DISTRIBUTED'

  return (
    <article className="admin-request-card">
      <div className="admin-record-top">
        <div className="admin-record-identity">
          <span className="admin-record-type">
            {request.itemType} · {request.quantity} · {request.urgency}
          </span>
          <span className="admin-record-id">Request ID: {request.requestId}</span>
        </div>
        <StatusBadge status={request.status} />
      </div>
      <dl className="admin-record-summary">
        <div><dt>Beneficiary ID</dt><dd className="admin-wrap">{request.beneficiaryId}</dd></div>
        <div><dt>Location</dt><dd>{request.deliveryLocation}</dd></div>
        <div><dt>Submitted</dt><dd>{formatDate(request.createdAt)}</dd></div>
        <div>
          <dt>Matching</dt>
          <dd className="admin-wrap">
            {request.matchedDonationId || (request.status === 'APPROVED'
              ? 'Unmatched'
              : 'Available after approval')}
          </dd>
        </div>
      </dl>
      {request.imageAvailable && (
        <AuthenticatedImage
          path={`/admin/beneficiary-requests/${encodeURIComponent(request.requestId)}/image`}
          alt={`Photo for ${request.itemType} beneficiary request`}
        />
      )}

      <div className="admin-record-actions">
        <Button variant="quiet" onClick={onToggleDetails} aria-expanded={isExpanded}>
          {isExpanded ? 'Hide details' : 'View details'}
        </Button>
        {canReview && (
          <>
            <Button onClick={onApprove} disabled={actionBusy}>Approve</Button>
            <Button
              variant="quiet"
              className="button--danger"
              onClick={onBeginReject}
              disabled={actionBusy}
            >
              Reject
            </Button>
          </>
        )}
        {canFindMatches && (
          <Button variant="quiet" onClick={onLoadMatches} disabled={matchesLoading}>
            {matching ? 'Hide matches' : 'Find matches'}
          </Button>
        )}
        {canFulfill && (
          <Button onClick={onFulfill} disabled={actionBusy}>Mark fulfilled</Button>
        )}
      </div>

      {showFulfillmentWait && (
        <p className="admin-inline-note">
          Fulfillment becomes available after matched donation {request.matchedDonationId} is distributed.
        </p>
      )}

      {isExpanded && (
        <div className="admin-card-expansion">
          <BeneficiaryRequestDetails request={request} />
        </div>
      )}

      {rejecting && (
        <form className="admin-rejection-form" onSubmit={onReject} noValidate>
          <FormField
            id={`rejection-reason-${request.requestId}`}
            as="textarea"
            label="Rejection reason"
            hint="Required, up to 500 characters."
            maxLength={500}
            rows={3}
            value={rejectionReason}
            error={rejectionError}
            onChange={(event) => onRejectionReasonChange(event.target.value)}
            required
          />
          <div className="admin-record-actions">
            <Button type="submit" disabled={actionBusy}>
              {actionLoading ? <LoadingIndicator label="Rejecting request" /> : 'Confirm rejection'}
            </Button>
            <Button
              variant="quiet"
              onClick={onCancelReject}
              disabled={actionBusy}
            >
              Keep request pending
            </Button>
          </div>
        </form>
      )}

      {matching && (
        <div className="admin-card-expansion">
          {matchesLoading ? (
            <LoadingIndicator label="Finding matching donations" />
          ) : matchesError ? (
            <InlineAlert>{matchesError}</InlineAlert>
          ) : candidates.length === 0 ? (
            <p className="admin-muted">No available donations match this request right now.</p>
          ) : (
            <div className="admin-candidate-list">
              {candidates.map((candidate) => (
                <article className="admin-candidate-card" key={candidate.donationId}>
                  <div>
                    <strong>{candidate.itemType} · {candidate.quantity} items</strong>
                    <span className="admin-wrap">Donation ID: {candidate.donationId}</span>
                    <span>{candidate.pickupLocation}</span>
                    <StatusBadge status={candidate.status} />
                  </div>
                  <Button onClick={() => onMatch(candidate)} disabled={actionBusy}>
                    Match donation
                  </Button>
                </article>
              ))}
            </div>
          )}
        </div>
      )}
      {notice && <InlineAlert tone={notice.tone}>{notice.message}</InlineAlert>}
    </article>
  )
}

function BeneficiaryRequestManagement({
  requests,
  donations,
  loading,
  error,
  onRefreshRequests,
  onRefreshAll,
}) {
  const [statusFilter, setStatusFilter] = useState('')
  const [expandedRequestId, setExpandedRequestId] = useState('')
  const [rejectingRequestId, setRejectingRequestId] = useState('')
  const [rejectionReason, setRejectionReason] = useState('')
  const [rejectionError, setRejectionError] = useState('')
  const [matchingRequestId, setMatchingRequestId] = useState('')
  const [candidates, setCandidates] = useState([])
  const [matchesLoading, setMatchesLoading] = useState(false)
  const [matchesError, setMatchesError] = useState('')
  const [actionRequestId, setActionRequestId] = useState('')
  const [notices, setNotices] = useState({})

  const filteredRequests = useMemo(
    () => requests.filter((request) => !statusFilter || request.status === statusFilter),
    [requests, statusFilter],
  )

  function setNotice(requestId, message, tone = 'success') {
    setNotices((current) => ({
      ...current,
      [requestId]: { message, tone },
    }))
  }

  async function handleApprove(request) {
    if (actionRequestId || request.status !== 'PENDING') {
      return
    }
    if (!window.confirm(`Approve beneficiary request ${request.requestId}?`)) {
      return
    }
    setActionRequestId(request.requestId)
    setNotice(request.requestId, '')
    try {
      await approveBeneficiaryRequest(request.requestId)
      setNotice(request.requestId, 'Request approved.')
      await onRefreshAll()
    } catch (requestError) {
      setNotice(request.requestId, getErrorMessage(requestError), 'error')
    } finally {
      setActionRequestId('')
    }
  }

  function beginReject(request) {
    setRejectingRequestId(request.requestId)
    setRejectionReason('')
    setRejectionError('')
    setNotice(request.requestId, '')
  }

  async function handleReject(event, request) {
    event.preventDefault()
    if (actionRequestId || request.status !== 'PENDING') {
      return
    }
    const reason = rejectionReason.trim()
    if (!reason || reason.length > 500) {
      setRejectionError('Enter a rejection reason of up to 500 characters.')
      return
    }
    if (!window.confirm(`Reject beneficiary request ${request.requestId}?`)) {
      return
    }

    setActionRequestId(request.requestId)
    setRejectionError('')
    try {
      await rejectBeneficiaryRequest(request.requestId, reason)
      setNotice(request.requestId, 'Request rejected.')
      setRejectingRequestId('')
      setRejectionReason('')
      await onRefreshAll()
    } catch (requestError) {
      setNotice(request.requestId, getErrorMessage(requestError), 'error')
    } finally {
      setActionRequestId('')
    }
  }

  async function handleLoadMatches(request) {
    if (matchingRequestId === request.requestId) {
      setMatchingRequestId('')
      setCandidates([])
      setMatchesError('')
      return
    }
    if (request.status !== 'APPROVED' || request.matchedDonationId) {
      return
    }

    setMatchingRequestId(request.requestId)
    setCandidates([])
    setMatchesError('')
    setMatchesLoading(true)
    try {
      const result = await getBeneficiaryRequestMatches(request.requestId)
      setCandidates(result)
    } catch (requestError) {
      setMatchesError(getErrorMessage(requestError))
    } finally {
      setMatchesLoading(false)
    }
  }

  async function handleMatch(request, candidate) {
    if (
      actionRequestId ||
      request.status !== 'APPROVED' ||
      request.matchedDonationId ||
      candidate.status !== 'AVAILABLE' ||
      candidate.itemType !== request.itemType ||
      candidate.quantity < request.quantity
    ) {
      return
    }
    if (!window.confirm(
      `Match donation ${candidate.donationId} to request ${request.requestId}?`,
    )) {
      return
    }

    setActionRequestId(request.requestId)
    setNotice(request.requestId, '')
    try {
      await matchDonationToRequest(request.requestId, candidate.donationId)
      setNotice(request.requestId, 'Donation matched to the request.')
      setMatchingRequestId('')
      setCandidates([])
      await onRefreshAll()
    } catch (requestError) {
      setNotice(request.requestId, getErrorMessage(requestError), 'error')
    } finally {
      setActionRequestId('')
    }
  }

  async function handleFulfill(request) {
    const matchedDonation = donations.find(
      (donation) => donation.donationId === request.matchedDonationId,
    )
    if (
      actionRequestId ||
      request.status !== 'APPROVED' ||
      !request.matchedDonationId ||
      matchedDonation?.status !== 'DISTRIBUTED'
    ) {
      return
    }
    if (!window.confirm(`Mark request ${request.requestId} fulfilled?`)) {
      return
    }

    setActionRequestId(request.requestId)
    setNotice(request.requestId, '')
    try {
      await fulfillBeneficiaryRequest(request.requestId)
      setNotice(request.requestId, 'Request marked fulfilled.')
      await onRefreshAll()
    } catch (requestError) {
      setNotice(request.requestId, getErrorMessage(requestError), 'error')
    } finally {
      setActionRequestId('')
    }
  }

  return (
    <section className="admin-section" aria-labelledby="admin-requests-title">
      <div className="admin-section-heading">
        <div>
          <span className="eyebrow">Beneficiary support</span>
          <h2 id="admin-requests-title">Beneficiary requests</h2>
        </div>
        <Button variant="quiet" onClick={onRefreshRequests} disabled={loading}>
          {loading ? <LoadingIndicator label="Refreshing" /> : 'Refresh'}
        </Button>
      </div>
      {error && <InlineAlert>{error}</InlineAlert>}
      <div className="admin-request-filter">
        <FormField
          id="admin-request-status-filter"
          as="select"
          label="Filter by status"
          value={statusFilter}
          onChange={(event) => setStatusFilter(event.target.value)}
        >
          <option value="">All statuses</option>
          {REQUEST_STATUSES.map((status) => <option key={status} value={status}>{status}</option>)}
        </FormField>
      </div>
      {loading ? (
        <div className="admin-empty-state"><LoadingIndicator label="Loading beneficiary requests" /></div>
      ) : requests.length === 0 && error ? (
        <div className="admin-empty-state">
          <Button variant="quiet" onClick={onRefreshRequests}>Retry loading requests</Button>
        </div>
      ) : requests.length === 0 ? (
        <div className="admin-empty-state"><p>No beneficiary requests have been submitted.</p></div>
      ) : filteredRequests.length === 0 ? (
        <div className="admin-empty-state"><p>No requests match this status.</p></div>
      ) : (
        <div className="admin-record-list">
          {filteredRequests.map((request) => {
            const matchedDonation = donations.find(
              (donation) => donation.donationId === request.matchedDonationId,
            )
            return (
              <BeneficiaryRequestCard
                key={request.requestId}
                request={request}
                matchedDonation={matchedDonation}
                isExpanded={expandedRequestId === request.requestId}
                rejecting={rejectingRequestId === request.requestId}
                rejectionReason={rejectionReason}
                rejectionError={rejectionError}
                matching={matchingRequestId === request.requestId}
                candidates={candidates}
                matchesLoading={matchesLoading}
                matchesError={matchesError}
                actionLoading={actionRequestId === request.requestId}
                actionBusy={Boolean(actionRequestId)}
                notice={notices[request.requestId]}
                onToggleDetails={() => setExpandedRequestId(
                  expandedRequestId === request.requestId ? '' : request.requestId,
                )}
                onApprove={() => handleApprove(request)}
                onBeginReject={() => beginReject(request)}
                onCancelReject={() => {
                  setRejectingRequestId('')
                  setRejectionReason('')
                  setRejectionError('')
                }}
                onRejectionReasonChange={(value) => {
                  setRejectionReason(value)
                  setRejectionError('')
                }}
                onReject={(event) => handleReject(event, request)}
                onLoadMatches={() => handleLoadMatches(request)}
                onMatch={(candidate) => handleMatch(request, candidate)}
                onFulfill={() => handleFulfill(request)}
              />
            )
          })}
        </div>
      )}
    </section>
  )
}

export default function AdminDashboardPage() {
  const { session } = useAuth()
  const [activeSection, setActiveSection] = useState('overview')
  const [donations, setDonations] = useState([])
  const [donationsLoading, setDonationsLoading] = useState(true)
  const [donationsError, setDonationsError] = useState('')
  const [volunteers, setVolunteers] = useState([])
  const [volunteersLoading, setVolunteersLoading] = useState(true)
  const [volunteersError, setVolunteersError] = useState('')
  const [requests, setRequests] = useState([])
  const [requestsLoading, setRequestsLoading] = useState(true)
  const [requestsError, setRequestsError] = useState('')
  const [statistics, setStatistics] = useState(null)
  const [statisticsLoading, setStatisticsLoading] = useState(true)
  const [statisticsError, setStatisticsError] = useState('')

  const refreshDonations = useCallback(async () => {
    setDonationsLoading(true)
    setDonationsError('')
    try {
      setDonations(sortNewest(await getAllDonations()))
    } catch (error) {
      setDonationsError(getErrorMessage(error))
    } finally {
      setDonationsLoading(false)
    }
  }, [])

  const refreshVolunteers = useCallback(async () => {
    setVolunteersLoading(true)
    setVolunteersError('')
    try {
      setVolunteers(await getVolunteers())
    } catch (error) {
      setVolunteersError(getErrorMessage(error))
    } finally {
      setVolunteersLoading(false)
    }
  }, [])

  const refreshRequests = useCallback(async () => {
    setRequestsLoading(true)
    setRequestsError('')
    try {
      setRequests(sortNewest(await getBeneficiaryRequests()))
    } catch (error) {
      setRequestsError(getErrorMessage(error))
    } finally {
      setRequestsLoading(false)
    }
  }, [])

  const refreshStatistics = useCallback(async () => {
    setStatisticsLoading(true)
    setStatisticsError('')
    try {
      setStatistics(await getAdminStatistics())
    } catch (error) {
      setStatisticsError(getErrorMessage(error))
    } finally {
      setStatisticsLoading(false)
    }
  }, [])

  const refreshAll = useCallback(async () => {
    await Promise.all([
      refreshDonations(),
      refreshVolunteers(),
      refreshRequests(),
      refreshStatistics(),
    ])
  }, [refreshDonations, refreshRequests, refreshStatistics, refreshVolunteers])

  const refreshDonationsAndStatistics = useCallback(async () => {
    await Promise.all([refreshDonations(), refreshStatistics()])
  }, [refreshDonations, refreshStatistics])

  function mergeDonationUpdate(update) {
    setDonations((current) => current.map((donation) => {
      if (donation.donationId !== update.donationId) {
        return donation
      }
      return {
        ...donation,
        ...update,
        status: update.donationStatus ?? update.status ?? donation.status,
        pickupScheduledAt:
          update.scheduledAt ?? update.pickupScheduledAt ?? donation.pickupScheduledAt,
        pickupScheduleStatus:
          update.pickupScheduleStatus ?? donation.pickupScheduleStatus,
      }
    }))
  }

  useEffect(() => {
    let active = true
    Promise.allSettled([
      getAllDonations(),
      getVolunteers(),
      getBeneficiaryRequests(),
      getAdminStatistics(),
    ]).then(([donationResult, volunteerResult, requestResult, statisticsResult]) => {
      if (!active) {
        return
      }
      if (donationResult.status === 'fulfilled') {
        setDonations(sortNewest(donationResult.value))
      } else {
        setDonationsError(getErrorMessage(donationResult.reason))
      }
      if (volunteerResult.status === 'fulfilled') {
        setVolunteers(volunteerResult.value)
      } else {
        setVolunteersError(getErrorMessage(volunteerResult.reason))
      }
      if (requestResult.status === 'fulfilled') {
        setRequests(sortNewest(requestResult.value))
      } else {
        setRequestsError(getErrorMessage(requestResult.reason))
      }
      if (statisticsResult.status === 'fulfilled') {
        setStatistics(statisticsResult.value)
      } else {
        setStatisticsError(getErrorMessage(statisticsResult.reason))
      }
      setDonationsLoading(false)
      setVolunteersLoading(false)
      setRequestsLoading(false)
      setStatisticsLoading(false)
    })
    return () => {
      active = false
    }
  }, [])

  const matchedDonationIds = useMemo(
    () => new Set(
      requests
        .map((request) => request.matchedDonationId)
        .filter(Boolean),
    ),
    [requests],
  )

  const metrics = [
    {
      label: 'Total donations',
      value: statisticsLoading || !statistics ? '—' : statistics.totalDonations,
      icon: '✦',
      accent: 'total',
    },
    ...DONATION_STATUSES.map((status) => ({
      label: `${status.replaceAll('_', ' ')} donations`,
      value: statisticsLoading || !statistics
        ? '—'
        : statistics.donationsByStatus[status] ?? 0,
      icon: status === 'DISTRIBUTED' ? '⌂' : status === 'CANCELLED' ? '−' : '•',
      accent: `donation-${status.toLowerCase()}`,
    })),
    {
      label: 'Pending requests',
      value: statisticsLoading || !statistics
        ? '—'
        : statistics.beneficiaryRequestsByStatus.PENDING ?? 0,
      icon: '◷',
      accent: 'request-pending',
    },
    {
      label: 'Approved requests',
      value: statisticsLoading || !statistics
        ? '—'
        : statistics.beneficiaryRequestsByStatus.APPROVED ?? 0,
      icon: '✓',
      accent: 'request-approved',
    },
    {
      label: 'Total volunteers',
      value: statisticsLoading || !statistics ? '—' : statistics.totalVolunteers,
      icon: '↗',
      accent: 'volunteers',
    },
    {
      label: 'Total requests',
      value: statisticsLoading || !statistics ? '—' : statistics.totalBeneficiaryRequests,
      icon: '♡',
      accent: 'request-approved',
    },
    {
      label: 'Pickup schedules',
      value: statisticsLoading || !statistics ? '—' : statistics.totalPickupSchedules,
      icon: '◷',
      accent: 'request-pending',
    },
    {
      label: 'Completed distributions',
      value: statisticsLoading || !statistics ? '—' : statistics.completedDistributions,
      icon: '⌂',
      accent: 'donation-distributed',
    },
  ]

  function navigateToSection(section) {
    setActiveSection(section)
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  return (
    <section className="admin-dashboard">
      <div className="admin-dashboard__inner">
        <header className="admin-welcome">
          <div>
            <span className="eyebrow"><span className="eyebrow__dot" /> Administration</span>
            <h1>Welcome back.</h1>
            <p>Coordinate donations, volunteers and requests across the WarmConnect community.</p>
            <span className="admin-welcome__identity">
              Signed in as <strong>{session.email}</strong>
            </span>
          </div>
          <Button variant="quiet" onClick={refreshAll}>
            Refresh dashboard
          </Button>
        </header>

        <section className="admin-metrics" aria-label="Platform summary">
          {metrics.map((metric) => (
            <MetricCard key={metric.label} {...metric} />
          ))}
        </section>
        {statisticsError && <InlineAlert>{statisticsError}</InlineAlert>}
        <section className="admin-overview-grid" aria-label="Statistics breakdown">
          {[
            ['Donation statuses', statistics?.donationsByStatus],
            ['Request statuses', statistics?.beneficiaryRequestsByStatus],
            ['Pickup statuses', statistics?.pickupSchedulesByStatus],
            ['Donation item types', statistics?.donationsByItemType],
          ].map(([title, breakdown]) => (
            <article className="admin-overview-panel" key={title}>
              <div className="admin-overview-panel__heading">
                <h3>{title}</h3>
              </div>
              {statisticsLoading ? (
                <LoadingIndicator label={`Loading ${title.toLowerCase()}`} />
              ) : statisticsError ? (
                <p className="admin-muted">Statistics are unavailable.</p>
              ) : (
                <ul className="admin-overview-list">
                  {Object.entries(breakdown ?? {}).map(([label, count]) => (
                    <li key={label}>
                      <span>{label.replaceAll('_', ' ')}</span>
                      <strong>{count}</strong>
                    </li>
                  ))}
                </ul>
              )}
            </article>
          ))}
        </section>

        <div className="admin-console">
          <nav className="admin-sidebar" aria-label="Admin dashboard sections">
            <span className="admin-sidebar__eyebrow">Workspace</span>
            {ADMIN_SECTIONS.map((section) => (
              <button
                key={section.id}
                type="button"
                className={`admin-sidebar__link${activeSection === section.id
                  ? ' admin-sidebar__link--active'
                  : ''}`}
                aria-current={activeSection === section.id ? 'page' : undefined}
                onClick={() => navigateToSection(section.id)}
              >
                <span aria-hidden="true">{section.icon}</span>
                {section.label}
              </button>
            ))}
          </nav>

          <div className="admin-console__content">
            {activeSection === 'overview' && (
              <AdminOverview
                donations={donations}
                requests={requests}
                donationLoading={donationsLoading}
                donationError={donationsError}
                requestLoading={requestsLoading}
                requestError={requestsError}
                onNavigate={navigateToSection}
              />
            )}
            {activeSection === 'donations' && (
              <DonationManagement
                donations={donations}
                matchedDonationIds={matchedDonationIds}
                matchInformationAvailable={!requestsLoading && !requestsError}
                loading={donationsLoading}
                error={donationsError}
                onRefreshAll={refreshAll}
                onRefreshDonations={refreshDonationsAndStatistics}
              />
            )}
            {activeSection === 'pickup-schedules' && (
              <PickupScheduleManagement
                donations={donations}
                matchedDonationIds={matchedDonationIds}
                matchInformationAvailable={!requestsLoading && !requestsError}
                loading={donationsLoading}
                error={donationsError}
                onRefreshDonations={refreshDonationsAndStatistics}
                onDonationUpdated={mergeDonationUpdate}
              />
            )}
            {activeSection === 'volunteers' && (
              <VolunteerManagement
                volunteers={volunteers}
                loading={volunteersLoading}
                error={volunteersError}
                onRefreshAll={refreshAll}
                onRefreshVolunteers={refreshVolunteers}
              />
            )}
            {activeSection === 'requests' && (
              <BeneficiaryRequestManagement
                requests={requests}
                donations={donations}
                loading={requestsLoading}
                error={requestsError}
                onRefreshRequests={refreshRequests}
                onRefreshAll={refreshAll}
              />
            )}
          </div>
        </div>
      </div>
    </section>
  )
}
