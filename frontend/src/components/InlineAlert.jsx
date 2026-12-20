export default function InlineAlert({ children, tone = 'error' }) {
  if (!children) {
    return null
  }

  return (
    <div className={`inline-alert inline-alert--${tone}`} role={tone === 'error' ? 'alert' : 'status'}>
      <span className="inline-alert__icon" aria-hidden="true">
        {tone === 'error' ? '!' : '✓'}
      </span>
      <span>{children}</span>
    </div>
  )
}
