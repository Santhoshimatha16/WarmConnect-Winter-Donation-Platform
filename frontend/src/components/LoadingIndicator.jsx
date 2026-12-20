export default function LoadingIndicator({ label = 'Loading', className = '' }) {
  return (
    <span className={`loading-indicator ${className}`.trim()} role="status" aria-label={label}>
      <span className="loading-indicator__spinner" aria-hidden="true" />
      <span>{label}</span>
    </span>
  )
}
