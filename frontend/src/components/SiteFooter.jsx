import { Link } from 'react-router-dom'
import BrandMark from './BrandMark.jsx'

export default function SiteFooter() {
  return (
    <footer className="site-footer">
      <div className="site-footer__inner">
        <Link className="brand brand--footer" to="/">
          <BrandMark compact />
          <span className="brand__wordmark">
            Warm<span>Connect</span>
          </span>
        </Link>
        <p>Small acts of warmth. A stronger community all winter long.</p>
        <span className="site-footer__note">Made for neighbors, with care.</span>
      </div>
    </footer>
  )
}
