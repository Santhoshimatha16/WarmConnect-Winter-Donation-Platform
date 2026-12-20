import { useEffect, useMemo, useState } from 'react'
import FormField from './FormField.jsx'

const MAX_IMAGE_SIZE_BYTES = 5 * 1024 * 1024
const ACCEPTED_IMAGE_TYPES = ['image/jpeg', 'image/png', 'image/webp']

export default function ImageUploadField({
  id,
  label = 'Photo (optional)',
  file,
  onFileChange,
  validationError,
  onValidationChange,
  disabled = false,
}) {
  const [inputKey, setInputKey] = useState(0)
  const previewUrl = useMemo(
    () => file ? URL.createObjectURL(file) : '',
    [file],
  )

  useEffect(() => () => {
    if (previewUrl) {
      URL.revokeObjectURL(previewUrl)
    }
  }, [previewUrl])

  function handleChange(event) {
    const selectedFile = event.target.files?.[0] ?? null
    setInputKey((current) => current + 1)
    let error = ''
    if (selectedFile && !ACCEPTED_IMAGE_TYPES.includes(selectedFile.type)) {
      error = 'Choose a JPEG, PNG, or WebP image.'
    } else if (selectedFile && selectedFile.size > MAX_IMAGE_SIZE_BYTES) {
      error = 'Choose an image no larger than 5 MB.'
    }
    onValidationChange(error)
    onFileChange(error ? null : selectedFile)
  }

  return (
    <div className="image-upload-field">
      <FormField
        id={id}
        key={inputKey}
        label={label}
        type="file"
        accept="image/jpeg,image/png,image/webp"
        hint="JPEG, PNG, or WebP. Maximum size: 5 MB."
        error={validationError}
        onChange={handleChange}
        disabled={disabled}
      />
      {previewUrl && (
        <img className="image-upload-preview" src={previewUrl} alt="Selected image preview" />
      )}
    </div>
  )
}
