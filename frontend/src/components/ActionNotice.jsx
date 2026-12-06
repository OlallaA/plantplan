export default function ActionNotice({ children }) {
  return <div role="status" aria-atomic="true" className="action-notice">
    {children && <div className="action-notice-content">
      <span aria-hidden="true">✓</span>
      <span>{children}</span>
    </div>}
  </div>
}
