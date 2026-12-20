import { useCallback, useEffect, useState } from 'react'
import Button from '../../components/Button.jsx'
import AuthenticatedImage from '../../components/AuthenticatedImage.jsx'
import FormField from '../../components/FormField.jsx'
import ImageUploadField from '../../components/ImageUploadField.jsx'
import ImageUploadPanel from '../../components/ImageUploadPanel.jsx'
import InlineAlert from '../../components/InlineAlert.jsx'
import LoadingIndicator from '../../components/LoadingIndicator.jsx'
import useAuth from '../../hooks/useAuth.js'
import {
  cancelMyBeneficiaryRequest,
  createBeneficiaryRequest,
  getMyBeneficiaryRequest,
  getMyBeneficiaryRequests,
  uploadBeneficiaryRequestImage,
} from '../../services/beneficiaryRequestService.js'
import { getBeneficiaryStatistics } from '../../services/statisticsService.js'

const REQUEST_STATUSES = [
  { value: 'PENDING', label: 'Pending', icon: '◷' },
  { value: 'APPROVED', label: 'Approved', icon: '✓' },
  { value: 'FULFILLED', label: 'Fulfilled', icon: '⌂' },
  { value: 'REJECTED', label: 'Rejected', icon: '!' },
  { value: 'CANCELLED', label: 'Cancelled', icon: '−' },
]

const URGENCY_LEVELS = ['LOW', 'MEDIUM', 'HIGH']

const EMPTY_FORM = {
  itemType: '',
  quantity: '1',
  deliveryLocation: '',
  urgency: 'MEDIUM',
}

function getErrorMessage(error) {
  return error instanceof Error
    ? error.message
    : 'Something went wrong. Please try again.'
}

function sortRequests(requests) {
  return [...requests].sort((left, right) => (
    new Date(right.createdAt).getTime() - new Date(left.createdAt).getTime()
  ))
}

function formatDate(value) {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return 'Date unavailable'
  }
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(date)
}

function canCancelRequest(request) {
  return ['PENDING', 'APPROVED'].includes(request.status) &&
    request.matchedDonationId == null
}

function statusLabel(status) {
  return REQUEST_STATUSES.find((item) => item.value === status)?.label ?? status
}

function SummaryCard({ label, value, icon, accent }) {
  return (
    <article className={`beneficiary-summary-card beneficiary-summary-card--${accent}`}>
      <span className="beneficiary-summary-card__icon" aria-hidden="true">{icon}</span>
      <span className="beneficiary-summary-card__value">{value}</span>
      <span className="beneficiary-summary-card__label">{label}</span>
    </article>
  )
}

function RequestDetails({ request }) {
  return (
    <dl className="beneficiary-request-details">
      <div>
        <dt>Delivery location</dt>
        <dd>{request.deliveryLocation}</dd>
      </div>
      <div>
        <dt>Last updated</dt>
        <dd>{formatDate(request.updatedAt)}</dd>
      </div>
      {request.matchedDonationId && (
        <div>
          <dt>Matched donation</dt>
          <dd className="beneficiary-request-details__id">{request.matchedDonationId}</dd>
        </div>
      )}
      {request.rejectionReason && (
        <div>
          <dt>Review note</dt>
          <dd>{request.rejectionReason}</dd>
        </div>
      )}
      {request.reviewedAt && (
        <div>
          <dt>Reviewed</dt>
          <dd>{formatDate(request.reviewedAt)}</dd>
        </div>
      )}
      {request.fulfilledAt && (
        <div>
          <dt>Fulfilled</dt>
          <dd>{formatDate(request.fulfilledAt)}</dd>
        </div>
      )}
    </dl>
  )
}

function RequestCard({
  request,
  detailRequestId,
  requestDetails,
  detailLoading,
  detailError,
  cancellingId,
  onImageUploaded,
  onViewDetails,
  onCancel,
}) {
  const isExpanded = detailRequestId === request.requestId
  const urgency = request.urgency
  const status = request.status
  const matchingSummary = request.matchedDonationId
    ? `Matched donation: ${request.matchedDonationId}`
    : status === 'APPROVED'
      ? 'No donation matched yet'
      : 'Matching information appears after approval'

  return (
    <article className="beneficiary-request-card">
      <div className="beneficiary-request-card__top">
        <div className="beneficiary-request-card__identity">
          <span className="beneficiary-request-card__type">{request.itemType}</span>
          <span className="beneficiary-request-card__id">Request ID: {request.requestId}</span>
        </div>
        <span className={`beneficiary-status beneficiary-status--${status.toLowerCase()}`}>
          <span aria-hidden="true">
            {REQUEST_STATUSES.find((item) => item.value === status)?.icon ?? '•'}
          </span>
          {statusLabel(status)}
        </span>
      </div>

      <dl className="beneficiary-request-card__summary">
        <div>
          <dt>Quantity</dt>
          <dd>{request.quantity}</dd>
        </div>
        <div>
          <dt>Urgency</dt>
          <dd>
            <span className={`beneficiary-urgency beneficiary-urgency--${urgency.toLowerCase()}`}>
              {urgency}
            </span>
          </dd>
        </div>
        <div>
          <dt>Submitted</dt>
          <dd>{formatDate(request.createdAt)}</dd>
        </div>
        <div className="beneficiary-request-card__matching">
          <dt>Matching</dt>
          <dd>{matchingSummary}</dd>
        </div>
      </dl>

      {request.imageAvailable ? (
        <AuthenticatedImage
          path={`/beneficiary/requests/${encodeURIComponent(request.requestId)}/image`}
          alt={`Photo for ${request.itemType} request`}
        />
      ) : ['CANCELLED', 'REJECTED'].includes(request.status) ? null : (
        <ImageUploadPanel
          id={`beneficiary-request-image-${request.requestId}`}
          label="Add a photo"
          onUpload={(image) => uploadBeneficiaryRequestImage(request.requestId, image)}
          onUploaded={onImageUploaded}
        />
      )}

      {isExpanded && (
        <div className="beneficiary-request-card__expanded">
          {detailLoading ? (
            <LoadingIndicator label="Loading request details" />
          ) : detailError ? (
            <InlineAlert>{detailError}</InlineAlert>
          ) : requestDetails ? (
            <RequestDetails request={requestDetails} />
          ) : null}
        </div>
      )}

      <div className="beneficiary-request-card__actions">
        <Button
          variant="quiet"
          onClick={() => onViewDetails(request.requestId)}
          disabled={detailLoading}
          aria-expanded={isExpanded}
        >
          {isExpanded ? 'Hide details' : 'View details'}
        </Button>
        {canCancelRequest(request) && (
          <Button
            variant="quiet"
            className="button--danger"
            onClick={() => onCancel(request)}
            disabled={cancellingId === request.requestId}
          >
            {cancellingId === request.requestId
              ? <LoadingIndicator label="Cancelling request" />
              : 'Cancel request'}
          </Button>
        )}
      </div>
    </article>
  )
}

export default function BeneficiaryDashboardPage() {
  const { session } = useAuth()
  const [requests, setRequests] = useState([])
  const [requestsLoading, setRequestsLoading] = useState(true)
  const [requestsError, setRequestsError] = useState('')
  const [statistics, setStatistics] = useState(null)
  const [statisticsLoading, setStatisticsLoading] = useState(true)
  const [statisticsError, setStatisticsError] = useState('')
  const [form, setForm] = useState(EMPTY_FORM)
  const [fieldErrors, setFieldErrors] = useState({})
  const [isCreating, setIsCreating] = useState(false)
  const [createFeedback, setCreateFeedback] = useState({ message: '', tone: 'error' })
  const [cancellingId, setCancellingId] = useState('')
  const [requestFeedback, setRequestFeedback] = useState({ message: '', tone: 'error' })
  const [detailRequestId, setDetailRequestId] = useState('')
  const [requestDetails, setRequestDetails] = useState(null)
  const [detailLoading, setDetailLoading] = useState(false)
  const [detailError, setDetailError] = useState('')
  const [imageFile, setImageFile] = useState(null)
  const [imageValidationError, setImageValidationError] = useState('')

  const refreshStatistics = useCallback(async () => {
    setStatisticsLoading(true)
    setStatisticsError('')
    try {
      setStatistics(await getBeneficiaryStatistics())
    } catch (error) {
      setStatisticsError(getErrorMessage(error))
    } finally {
      setStatisticsLoading(false)
    }
  }, [])

  const refreshRequests = useCallback(async () => {
    setRequestsLoading(true)
    setRequestsError('')
    try {
      const result = await getMyBeneficiaryRequests()
      setRequests(sortRequests(result))
      await refreshStatistics()
    } catch (error) {
      setRequestsError(getErrorMessage(error))
    } finally {
      setRequestsLoading(false)
    }
  }, [refreshStatistics])

  useEffect(() => {
    let active = true
    getMyBeneficiaryRequests()
      .then((result) => {
        if (active) {
          setRequests(sortRequests(result))
        }
      })
      .catch((error) => {
        if (active) {
          setRequestsError(getErrorMessage(error))
        }
      })
      .finally(() => {
        if (active) {
          setRequestsLoading(false)
        }
      })
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    let active = true
    getBeneficiaryStatistics()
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

  function updateForm(field, value) {
    setForm((current) => ({ ...current, [field]: value }))
    setFieldErrors((current) => ({ ...current, [field]: '' }))
    setCreateFeedback({ message: '', tone: 'error' })
  }

  function validateForm() {
    const errors = {}
    if (!['BLANKET', 'JACKET', 'SWEATER'].includes(form.itemType)) {
      errors.itemType = 'Choose a winter item.'
    }
    if (!/^[1-9]\d*$/.test(form.quantity) || Number(form.quantity) > 1000) {
      errors.quantity = 'Enter a whole number between 1 and 1,000.'
    }
    if (!form.deliveryLocation.trim()) {
      errors.deliveryLocation = 'Enter your delivery location.'
    } else if (form.deliveryLocation.trim().length > 300) {
      errors.deliveryLocation = 'Location must be 300 characters or fewer.'
    }
    if (!URGENCY_LEVELS.includes(form.urgency)) {
      errors.urgency = 'Choose an urgency level.'
    }
    setFieldErrors(errors)
    return Object.keys(errors).length === 0 && !imageValidationError
  }

  async function handleCreateRequest(event) {
    event.preventDefault()
    setCreateFeedback({ message: '', tone: 'error' })
    if (!validateForm()) {
      return
    }

    const request = {
      itemType: form.itemType,
      quantity: Number(form.quantity),
      deliveryLocation: form.deliveryLocation.trim(),
      urgency: form.urgency,
    }
    setIsCreating(true)
    try {
      const createdRequest = await createBeneficiaryRequest(request)
      let message = 'Your request has been submitted for review.'
      let tone = 'success'
      if (imageFile) {
        try {
          await uploadBeneficiaryRequestImage(createdRequest.requestId, imageFile)
        } catch (imageError) {
          message = `Request created, but its image could not be uploaded: ${getErrorMessage(imageError)}. You can retry from the request card.`
          tone = 'error'
        }
      }
      setForm(EMPTY_FORM)
      setFieldErrors({})
      setImageFile(null)
      setImageValidationError('')
      setCreateFeedback({
        message,
        tone,
      })
      await refreshRequests()
    } catch (error) {
      setCreateFeedback({ message: getErrorMessage(error), tone: 'error' })
    } finally {
      setIsCreating(false)
    }
  }

  async function handleViewDetails(requestId) {
    if (detailRequestId === requestId && !detailLoading) {
      setDetailRequestId('')
      setRequestDetails(null)
      setDetailError('')
      return
    }

    setDetailRequestId(requestId)
    setRequestDetails(null)
    setDetailError('')
    setDetailLoading(true)
    try {
      const result = await getMyBeneficiaryRequest(requestId)
      setRequestDetails(result)
    } catch (error) {
      setDetailError(getErrorMessage(error))
    } finally {
      setDetailLoading(false)
    }
  }

  async function handleCancelRequest(request) {
    if (!canCancelRequest(request)) {
      return
    }
    const confirmed = window.confirm(
      `Cancel request ${request.requestId}? This cannot be undone.`,
    )
    if (!confirmed) {
      return
    }

    setRequestFeedback({ message: '', tone: 'error' })
    setCancellingId(request.requestId)
    try {
      await cancelMyBeneficiaryRequest(request.requestId)
      setRequestFeedback({
        message: 'Your request has been cancelled.',
        tone: 'success',
      })
      if (detailRequestId === request.requestId) {
        setDetailRequestId('')
        setRequestDetails(null)
      }
      await refreshRequests()
    } catch (error) {
      setRequestFeedback({ message: getErrorMessage(error), tone: 'error' })
    } finally {
      setCancellingId('')
    }
  }

  return (
    <section className="beneficiary-dashboard">
      <div className="beneficiary-dashboard__inner">
        <header className="beneficiary-welcome">
          <div>
            <span className="eyebrow"><span className="eyebrow__dot" /> Your support space</span>
            <h1>Welcome.</h1>
            <p>
              Keep track of your winter essentials request and its progress with care.
            </p>
            <span className="beneficiary-welcome__identity">
              Signed in as <strong>{session.email}</strong>
            </span>
          </div>
          <div className="beneficiary-welcome__mark" aria-hidden="true">
            <span>✳</span>
            <small>Here for<br />you</small>
          </div>
        </header>

        <section className="beneficiary-summary" aria-labelledby="beneficiary-summary-title">
          <div className="beneficiary-section-heading">
            <div>
              <span className="eyebrow">Your request journey</span>
              <h2 id="beneficiary-summary-title">Request overview</h2>
            </div>
          </div>
          <div className="beneficiary-summary__grid">
            <SummaryCard
              label="Total requests"
              value={statisticsLoading || !statistics ? '—' : statistics.totalRequests}
              icon="✦"
              accent="total"
            />
            {REQUEST_STATUSES.map((status) => (
              <SummaryCard
                key={status.value}
                label={status.label}
                value={statisticsLoading || !statistics
                  ? '—'
                  : statistics.requestsByStatus[status.value] ?? 0}
                icon={status.icon}
                accent={status.value.toLowerCase()}
              />
            ))}
          </div>
          {statisticsError && <InlineAlert>{statisticsError}</InlineAlert>}
        </section>

        <div className="beneficiary-workspace">
          <section className="beneficiary-panel" aria-labelledby="beneficiary-form-title">
            <div className="beneficiary-panel__heading">
              <span className="beneficiary-panel__icon" aria-hidden="true">✦</span>
              <div>
                <span className="eyebrow">Ask for what you need</span>
                <h2 id="beneficiary-form-title">Create a request</h2>
              </div>
            </div>
            <p className="beneficiary-panel__intro">
              Share a few details so our team can review your winter essentials request.
            </p>
            {createFeedback.message && (
              <InlineAlert tone={createFeedback.tone}>{createFeedback.message}</InlineAlert>
            )}
            <form className="beneficiary-request-form" onSubmit={handleCreateRequest} noValidate>
              <FormField
                id="beneficiary-item-type"
                as="select"
                label="Winter item"
                value={form.itemType}
                error={fieldErrors.itemType}
                onChange={(event) => updateForm('itemType', event.target.value)}
                required
              >
                <option value="" disabled>Select an item</option>
                <option value="BLANKET">Blanket</option>
                <option value="JACKET">Jacket</option>
                <option value="SWEATER">Sweater</option>
              </FormField>
              <FormField
                id="beneficiary-quantity"
                label="Quantity"
                type="number"
                min="1"
                max="1000"
                step="1"
                inputMode="numeric"
                value={form.quantity}
                error={fieldErrors.quantity}
                onChange={(event) => updateForm('quantity', event.target.value)}
                required
              />
              <FormField
                id="beneficiary-urgency"
                as="select"
                label="Urgency"
                value={form.urgency}
                error={fieldErrors.urgency}
                onChange={(event) => updateForm('urgency', event.target.value)}
                required
              >
                <option value="LOW">LOW - Can wait</option>
                <option value="MEDIUM">MEDIUM - Needed soon</option>
                <option value="HIGH">HIGH - Urgent need</option>
              </FormField>
              <FormField
                id="beneficiary-delivery-location"
                label="Delivery / pickup location"
                type="text"
                autoComplete="street-address"
                maxLength={300}
                value={form.deliveryLocation}
                error={fieldErrors.deliveryLocation}
                onChange={(event) => updateForm('deliveryLocation', event.target.value)}
                placeholder="Neighborhood, street or landmark"
                required
              />
              <ImageUploadField
                id="beneficiary-request-image"
                file={imageFile}
                onFileChange={setImageFile}
                validationError={imageValidationError}
                onValidationChange={setImageValidationError}
                disabled={isCreating}
              />
              <div className="beneficiary-request-form__actions">
                <Button type="submit" disabled={isCreating}>
                  {isCreating ? (
                    <LoadingIndicator label="Submitting request" />
                  ) : (
                    <>Submit request <span aria-hidden="true">→</span></>
                  )}
                </Button>
              </div>
            </form>
          </section>

          <section className="beneficiary-requests" aria-labelledby="beneficiary-requests-title">
            <div className="beneficiary-requests__heading">
              <div>
                <span className="eyebrow">Your request history</span>
                <h2 id="beneficiary-requests-title">My requests</h2>
              </div>
              <Button
                variant="quiet"
                onClick={refreshRequests}
                disabled={requestsLoading}
                aria-label="Refresh request history"
              >
                {requestsLoading ? <LoadingIndicator label="Refreshing" /> : 'Refresh'}
              </Button>
            </div>
            {requestFeedback.message && (
              <InlineAlert tone={requestFeedback.tone}>{requestFeedback.message}</InlineAlert>
            )}
            {requestsError && <InlineAlert>{requestsError}</InlineAlert>}
            {requestsLoading ? (
              <div className="beneficiary-requests__state">
                <LoadingIndicator label="Loading your requests" />
              </div>
            ) : requests.length === 0 ? (
              requestsError ? (
                <div className="beneficiary-requests__state">
                  <Button variant="quiet" onClick={refreshRequests}>Try loading again</Button>
                </div>
              ) : (
                <div className="beneficiary-requests__empty">
                  <span aria-hidden="true">❄</span>
                  <h3>No requests yet.</h3>
                  <p>Your requests will appear here so you can follow their progress.</p>
                </div>
              )
            ) : (
              <div className="beneficiary-request-list">
                {requests.map((request) => (
                  <RequestCard
                    key={request.requestId}
                    request={request}
                    detailRequestId={detailRequestId}
                    requestDetails={requestDetails}
                    detailLoading={detailLoading}
                    detailError={detailError}
                    cancellingId={cancellingId}
                    onImageUploaded={async () => {
                      setRequestFeedback({
                        message: 'Request image uploaded.',
                        tone: 'success',
                      })
                      await refreshRequests()
                    }}
                    onViewDetails={handleViewDetails}
                    onCancel={handleCancelRequest}
                  />
                ))}
              </div>
            )}
          </section>
        </div>
      </div>
    </section>
  )
}
