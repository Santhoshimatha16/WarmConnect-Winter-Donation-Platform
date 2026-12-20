import { useState } from 'react'
import Button from './Button.jsx'
import ImageUploadField from './ImageUploadField.jsx'
import InlineAlert from './InlineAlert.jsx'
import LoadingIndicator from './LoadingIndicator.jsx'

export default function ImageUploadPanel({ id, label, onUpload, onUploaded }) {
  const [file, setFile] = useState(null)
  const [validationError, setValidationError] = useState('')
  const [error, setError] = useState('')
  const [isUploading, setIsUploading] = useState(false)

  async function handleSubmit(event) {
    event.preventDefault()
    setError('')
    if (!file || validationError) {
      return
    }
    setIsUploading(true)
    try {
      await onUpload(file)
      setFile(null)
      setValidationError('')
      await onUploaded()
    } catch (uploadError) {
      setError(uploadError instanceof Error ? uploadError.message : 'The image could not be uploaded.')
    } finally {
      setIsUploading(false)
    }
  }

  return (
    <form className="image-upload-panel" onSubmit={handleSubmit} noValidate>
      <ImageUploadField
        id={id}
        label={label}
        file={file}
        onFileChange={setFile}
        validationError={validationError}
        onValidationChange={setValidationError}
        disabled={isUploading}
      />
      {error && <InlineAlert>{error}</InlineAlert>}
      <Button type="submit" disabled={!file || Boolean(validationError) || isUploading}>
        {isUploading ? <LoadingIndicator label="Uploading image" /> : 'Upload image'}
      </Button>
    </form>
  )
}
