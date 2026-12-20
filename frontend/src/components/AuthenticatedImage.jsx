import { useEffect, useState } from 'react'
import Button from './Button.jsx'
import InlineAlert from './InlineAlert.jsx'
import LoadingIndicator from './LoadingIndicator.jsx'
import { apiRequest } from '../services/api.js'

export default function AuthenticatedImage({ path, alt, className = '' }) {
  const [result, setResult] = useState(null)
  const [reloadKey, setReloadKey] = useState(0)
  const hasResult = result?.path === path && result?.reloadKey === reloadKey

  useEffect(() => {
    let active = true
    let objectUrl = ''
    apiRequest(path, { responseType: 'blob' })
      .then((image) => {
        if (active) {
          objectUrl = URL.createObjectURL(image)
          setResult({ path, reloadKey, imageUrl: objectUrl, loadError: '' })
        }
      })
      .catch((error) => {
        if (active) {
          setResult({
            path,
            reloadKey,
            imageUrl: '',
            loadError: error instanceof Error
              ? error.message
              : 'The image could not be loaded.',
          })
        }
      })
    return () => {
      active = false
      if (objectUrl) {
        URL.revokeObjectURL(objectUrl)
      }
    }
  }, [path, reloadKey])

  if (!hasResult) {
    return <LoadingIndicator label="Loading image" />
  }
  if (result.loadError) {
    return (
      <div className="authenticated-image__error">
        <InlineAlert>{result.loadError}</InlineAlert>
        <Button variant="quiet" onClick={() => setReloadKey((current) => current + 1)}>
          Retry image
        </Button>
      </div>
    )
  }
  return (
    <img
      className={`authenticated-image ${className}`.trim()}
      src={result.imageUrl}
      alt={alt}
    />
  )
}
