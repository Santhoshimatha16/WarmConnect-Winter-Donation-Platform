import Button from '../components/Button.jsx'

export default function NotFoundPage() {
  return (
    <section className="not-found">
      <span className="not-found__number">404</span>
      <h1>This path is still under the snow.</h1>
      <p>The page you’re looking for isn’t part of this WarmConnect stage yet.</p>
      <Button to="/">Return home</Button>
    </section>
  )
}
