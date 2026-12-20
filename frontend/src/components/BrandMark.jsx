export default function BrandMark({ compact = false }) {
  return (
    <span className={`brand-mark${compact ? ' brand-mark--compact' : ''}`} aria-hidden="true">
      <svg viewBox="0 0 40 40" focusable="false">
        <path d="M20 5v30M7 12.5l26 15M7 27.5l26-15M14.5 8.2l5.5 3.2 5.5-3.2M14.5 31.8l5.5-3.2 5.5 3.2M8.2 14.5l3.2-5.5 3.2 1.8M31.8 25.5l-3.2 5.5-3.2-1.8M8.2 25.5l3.2 5.5 3.2-1.8M31.8 14.5l-3.2-5.5-3.2 1.8" />
      </svg>
    </span>
  )
}
