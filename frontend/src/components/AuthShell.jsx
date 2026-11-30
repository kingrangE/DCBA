export default function AuthShell({ title, description, children, footer }) {
  return (
    <main className="auth-page">
      <section className="auth-panel">
        <div className="auth-card">
          <a className="wordmark" href="/" aria-label="DCBA 실무 가이드 홈">DCBA</a>
          <h1>{title}</h1>
          {description && <p className="muted">{description}</p>}
          {children}
          <p className="auth-footer">{footer}</p>
        </div>
      </section>
    </main>
  )
}
