import { useCallback, useEffect, useState } from 'react'
import Button from '../../components/Button.jsx'
import FormField from '../../components/FormField.jsx'
import AuthenticatedImage from '../../components/AuthenticatedImage.jsx'
import ImageUploadField from '../../components/ImageUploadField.jsx'
import ImageUploadPanel from '../../components/ImageUploadPanel.jsx'
import InlineAlert from '../../components/InlineAlert.jsx'
import LoadingIndicator from '../../components/LoadingIndicator.jsx'
import useAuth from '../../hooks/useAuth.js'
import {
  cancelDonation,
  createDonation,
  getMyDonations,
  uploadDonationImage,
  updateDonation,
} from '../../services/donationService.js'
import { getDonorStatistics } from '../../services/statisticsService.js'

const DONATION_STATUSES = [
  { value: 'AVAILABLE', label: 'Available', icon: '✳' },
  { value: 'ASSIGNED', label: 'Assigned', icon: '↗' },
  { value: 'PICKED_UP', label: 'Picked up', icon: '✓' },
  { value: 'DISTRIBUTED', label: 'Distributed', icon: '⌂' },
  { value: 'CANCELLED', label: 'Cancelled', icon: '−' },
]

const EMPTY_FORM = {
  itemType: '',
  quantity: '1',
  pickupLocation: '',
}

function donationIsEditable(donation) {
  return donation.status === 'AVAILABLE'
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

function getErrorMessage(error) {
  return error instanceof Error
    ? error.message
    : 'Something went wrong. Please try again.'
}

function sortDonations(donations) {
  return [...donations].sort((left, right) => (
    new Date(right.createdAt).getTime() - new Date(left.createdAt).getTime()
  ))
}

function DonationForm({
  editingDonation,
  form,
  fieldErrors,
  isSaving,
  feedback,
  imageFile,
  imageValidationError,
  onCancelEdit,
  onChange,
  onImageChange,
  onImageValidationChange,
  onSubmit,
}) {
  return (
    <section className="donor-panel donor-create-panel" aria-labelledby="donation-form-title">
      <div className="donor-panel__heading">
        <span className="donor-panel__icon" aria-hidden="true">✦</span>
        <div>
          <span className="eyebrow">{editingDonation ? 'Make an update' : 'Give what you can'}</span>
          <h2 id="donation-form-title">
            {editingDonation ? 'Edit donation' : 'Create a donation'}
          </h2>
        </div>
      </div>
      <p className="donor-panel__intro">
        Share a winter essential and help bring warmth to a neighbor.
      </p>

      <InlineAlert tone={feedback.tone}>{feedback.message}</InlineAlert>

      <form className="donation-form" onSubmit={onSubmit} noValidate>
        <FormField
          id="donation-item-type"
          as="select"
          label="Winter item"
          value={form.itemType}
          error={fieldErrors.itemType}
          onChange={(event) => onChange('itemType', event.target.value)}
          required
        >
          <option value="" disabled>Select an item</option>
          <option value="BLANKET">Blanket</option>
          <option value="JACKET">Jacket</option>
          <option value="SWEATER">Sweater</option>
        </FormField>
        <FormField
          id="donation-quantity"
          label="Quantity"
          type="number"
          min="1"
          max="1000"
          step="1"
          inputMode="numeric"
          value={form.quantity}
          error={fieldErrors.quantity}
          onChange={(event) => onChange('quantity', event.target.value)}
          required
        />
        <FormField
          id="donation-pickup-location"
          label="Pickup location"
          type="text"
          autoComplete="street-address"
          maxLength={500}
          value={form.pickupLocation}
          error={fieldErrors.pickupLocation}
          onChange={(event) => onChange('pickupLocation', event.target.value)}
          placeholder="Neighborhood, street or landmark"
          required
        />
        {!editingDonation && (
          <ImageUploadField
            id="donation-image"
            file={imageFile}
            onFileChange={onImageChange}
            validationError={imageValidationError}
            onValidationChange={onImageValidationChange}
            disabled={isSaving}
          />
        )}
        <div className="donation-form__actions">
          <Button type="submit" disabled={isSaving}>
            {isSaving ? (
              <LoadingIndicator label={editingDonation ? 'Saving changes' : 'Creating donation'} />
            ) : (
              <>{editingDonation ? 'Save changes' : 'Add donation'} <span aria-hidden="true">→</span></>
            )}
          </Button>
          {editingDonation && (
            <Button type="button" variant="quiet" onClick={onCancelEdit} disabled={isSaving}>
              Stop editing
            </Button>
          )}
        </div>
      </form>
    </section>
  )
}

function DonationImage({ donation, onUploaded }) {
  if (donation.imageAvailable) {
    return (
      <AuthenticatedImage
        path={`/donations/${encodeURIComponent(donation.donationId)}/image`}
        alt={`Photo for ${donation.itemType} donation`}
      />
    )
  }
  if (donation.status === 'CANCELLED') {
    return null
  }
  return (
    <ImageUploadPanel
      id={`donation-image-${donation.donationId}`}
      label="Add a photo"
      onUpload={(image) => uploadDonationImage(donation.donationId, image)}
      onUploaded={onUploaded}
    />
  )
}

function DonationCard({ donation, isCancelling, onCancel, onEdit, onImageUploaded }) {
  const isEditable = donationIsEditable(donation)
  const statusLabel = DONATION_STATUSES.find(
    (status) => status.value === donation.status,
  )?.label ?? donation.status

  return (
    <article className="donation-card">
      <div className="donation-card__top">
        <div>
          <span className="donation-card__type">{donation.itemType}</span>
          <span className="donation-card__id">ID: {donation.donationId}</span>
        </div>
        <span className={`donation-status donation-status--${donation.status.toLowerCase()}`}>
          <span aria-hidden="true">{DONATION_STATUSES.find(
            (status) => status.value === donation.status,
          )?.icon ?? '•'}</span>
          {statusLabel}
        </span>
      </div>
      <dl className="donation-card__details">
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
      <DonationImage donation={donation} onUploaded={onImageUploaded} />
      {isEditable && (
        <div className="donation-card__actions">
          <Button variant="quiet" onClick={() => onEdit(donation)}>
            Edit
          </Button>
          <Button
            variant="quiet"
            className="button--danger"
            onClick={() => onCancel(donation)}
            disabled={isCancelling}
          >
            {isCancelling ? <LoadingIndicator label="Cancelling" /> : 'Cancel donation'}
          </Button>
        </div>
      )}
    </article>
  )
}

export default function DonorDashboardPage() {
  const { session } = useAuth()
  const [donations, setDonations] = useState([])
  const [isLoading, setIsLoading] = useState(true)
  const [statistics, setStatistics] = useState(null)
  const [statisticsLoading, setStatisticsLoading] = useState(true)
  const [statisticsError, setStatisticsError] = useState('')
  const [isSaving, setIsSaving] = useState(false)
  const [cancellingId, setCancellingId] = useState('')
  const [loadError, setLoadError] = useState('')
  const [feedback, setFeedback] = useState({ message: '', tone: 'error' })
  const [editingDonation, setEditingDonation] = useState(null)
  const [form, setForm] = useState(EMPTY_FORM)
  const [fieldErrors, setFieldErrors] = useState({})
  const [imageFile, setImageFile] = useState(null)
  const [imageValidationError, setImageValidationError] = useState('')

  const refreshStatistics = useCallback(async () => {
    setStatisticsLoading(true)
    setStatisticsError('')
    try {
      setStatistics(await getDonorStatistics())
    } catch (error) {
      setStatisticsError(getErrorMessage(error))
    } finally {
      setStatisticsLoading(false)
    }
  }, [])

  const refreshDonations = useCallback(async () => {
    setIsLoading(true)
    setLoadError('')
    try {
      const result = await getMyDonations()
      setDonations(sortDonations(result))
      await refreshStatistics()
    } catch (error) {
      setLoadError(getErrorMessage(error))
    } finally {
      setIsLoading(false)
    }
  }, [refreshStatistics])

  useEffect(() => {
    let active = true
    getMyDonations()
      .then((result) => {
        if (active) {
          setDonations(sortDonations(result))
        }
      })
      .catch((error) => {
        if (active) {
          setLoadError(getErrorMessage(error))
        }
      })
      .finally(() => {
        if (active) {
          setIsLoading(false)
        }
      })
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    let active = true
    getDonorStatistics()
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
    setFeedback({ message: '', tone: 'error' })
  }

  function resetForm() {
    setForm(EMPTY_FORM)
    setEditingDonation(null)
    setFieldErrors({})
    setImageFile(null)
    setImageValidationError('')
  }

  function startEditing(donation) {
    setEditingDonation(donation)
    setForm({
      itemType: donation.itemType,
      quantity: String(donation.quantity),
      pickupLocation: donation.pickupLocation,
    })
    setFieldErrors({})
    setImageFile(null)
    setImageValidationError('')
    setFeedback({ message: '', tone: 'error' })
    document.getElementById('donation-form-title')?.scrollIntoView({
      behavior: 'smooth',
      block: 'center',
    })
  }

  function validateForm() {
    const errors = {}
    if (!form.itemType) {
      errors.itemType = 'Choose a winter item.'
    }
    if (!/^[1-9]\d*$/.test(form.quantity) || Number(form.quantity) > 1000) {
      errors.quantity = 'Enter a whole number between 1 and 1,000.'
    }
    if (!form.pickupLocation.trim()) {
      errors.pickupLocation = 'Enter a pickup location.'
    } else if (form.pickupLocation.trim().length > 500) {
      errors.pickupLocation = 'Pickup location must be 500 characters or fewer.'
    }
    setFieldErrors(errors)
    return Object.keys(errors).length === 0 && !imageValidationError
  }

  async function handleSubmit(event) {
    event.preventDefault()
    setFeedback({ message: '', tone: 'error' })
    if (!validateForm()) {
      return
    }

    const request = {
      itemType: form.itemType,
      quantity: Number(form.quantity),
      pickupLocation: form.pickupLocation.trim(),
    }
    setIsSaving(true)
    try {
      if (editingDonation) {
        await updateDonation(editingDonation.donationId, request)
        setFeedback({ message: 'Your donation details have been updated.', tone: 'success' })
      } else {
        const donation = await createDonation(request)
        let message = 'Thank you. Your donation has been added.'
        let tone = 'success'
        if (imageFile) {
          try {
            await uploadDonationImage(donation.donationId, imageFile)
          } catch (imageError) {
            message = `Donation created, but its image could not be uploaded: ${getErrorMessage(imageError)}. You can retry from the donation card.`
            tone = 'error'
          }
        }
        setFeedback({ message, tone })
      }
      resetForm()
      await refreshDonations()
    } catch (error) {
      setFeedback({ message: getErrorMessage(error), tone: 'error' })
    } finally {
      setIsSaving(false)
    }
  }

  async function handleCancel(donation) {
    const confirmed = window.confirm(
      `Cancel donation ${donation.donationId}? This cannot be undone.`,
    )
    if (!confirmed) {
      return
    }

    setFeedback({ message: '', tone: 'error' })
    setCancellingId(donation.donationId)
    try {
      await cancelDonation(donation.donationId)
      if (editingDonation?.donationId === donation.donationId) {
        resetForm()
      }
      setFeedback({ message: 'Your donation has been cancelled.', tone: 'success' })
      await refreshDonations()
    } catch (error) {
      setFeedback({ message: getErrorMessage(error), tone: 'error' })
    } finally {
      setCancellingId('')
    }
  }

  async function handleDonationImageUploaded() {
    setFeedback({ message: 'Donation image uploaded.', tone: 'success' })
    await refreshDonations()
  }

  return (
    <section className="donor-dashboard">
      <div className="donor-dashboard__inner">
        <header className="donor-welcome">
          <div>
            <span className="eyebrow"><span className="eyebrow__dot" /> Your giving space</span>
            <h1>Welcome back.</h1>
            <p>
              Every warm layer you share helps a neighbor feel cared for this winter.
            </p>
            <span className="donor-welcome__identity">
              Signed in as <strong>{session.email}</strong>
            </span>
          </div>
          <div className="donor-welcome__mark" aria-hidden="true">
            <span>✳</span>
            <small>Warmth<br />travels</small>
          </div>
        </header>

        <section className="donor-summary" aria-labelledby="donation-summary-title">
          <div className="donor-section-heading">
            <div>
              <span className="eyebrow">Your community impact</span>
              <h2 id="donation-summary-title">Donation overview</h2>
            </div>
          </div>
          <div className="donor-summary__grid">
            <SummaryCard
              label="Total donations"
              value={statisticsLoading || !statistics ? '—' : statistics.totalDonations}
              icon="✦"
              accent="total"
            />
            {DONATION_STATUSES.map((status) => (
              <SummaryCard
                key={status.value}
                label={status.label}
                value={statisticsLoading || !statistics
                  ? '—'
                  : statistics.donationsByStatus[status.value] ?? 0}
                icon={status.icon}
                accent={status.value.toLowerCase()}
              />
            ))}
          </div>
          {statisticsError && <InlineAlert>{statisticsError}</InlineAlert>}
        </section>

        <div className="donor-workspace">
          <DonationForm
            editingDonation={editingDonation}
            form={form}
            fieldErrors={fieldErrors}
            isSaving={isSaving}
            feedback={feedback}
            imageFile={imageFile}
            imageValidationError={imageValidationError}
            onCancelEdit={resetForm}
            onChange={updateForm}
            onImageChange={setImageFile}
            onImageValidationChange={setImageValidationError}
            onSubmit={handleSubmit}
          />

          <section className="donor-history" aria-labelledby="donations-title">
            <div className="donor-history__heading">
              <div>
                <span className="eyebrow">A record of your kindness</span>
                <h2 id="donations-title">My donations</h2>
              </div>
              <Button
                variant="quiet"
                onClick={refreshDonations}
                disabled={isLoading}
                aria-label="Refresh donation history"
              >
                {isLoading ? <LoadingIndicator label="Refreshing" /> : 'Refresh'}
              </Button>
            </div>
            {loadError && <InlineAlert>{loadError}</InlineAlert>}
            {isLoading ? (
              <div className="donor-history__state">
                <LoadingIndicator label="Loading your donations" />
              </div>
            ) : donations.length === 0 ? (
              <div className="donor-history__empty">
                <span aria-hidden="true">❄</span>
                <h3>Your donation story starts here.</h3>
                <p>Add your first winter essential and we’ll keep its journey together.</p>
              </div>
            ) : (
              <div className="donation-list">
                {donations.map((donation) => (
                  <DonationCard
                    key={donation.donationId}
                    donation={donation}
                    isCancelling={cancellingId === donation.donationId}
                    onCancel={handleCancel}
                    onEdit={startEditing}
                    onImageUploaded={handleDonationImageUploaded}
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

function SummaryCard({ label, value, icon, accent }) {
  return (
    <article className={`donor-summary-card donor-summary-card--${accent}`}>
      <span className="donor-summary-card__icon" aria-hidden="true">{icon}</span>
      <span className="donor-summary-card__value">{value}</span>
      <span className="donor-summary-card__label">{label}</span>
    </article>
  )
}
