export default function EmptyInventory({ illustration, children }) {
  return <div className="empty-inventory">
    <div className="empty-inventory-art" aria-hidden="true">{illustration}</div>
    <div className="empty-inventory-content">{children}</div>
  </div>
}
