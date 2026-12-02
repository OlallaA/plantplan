import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import GardenForm from './GardenForm.jsx'

export default function GardenEditor({ garden, token, onSignOut, onSaved }) {
  const { t } = useTranslation()
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [saved, setSaved] = useState(false)
  const editButton = useRef(null)
  const editorId = `garden-editor-${garden.id}`

  function closeEditor() {
    setEditing(false)
    editButton.current?.focus()
  }

  function toggleEditor() {
    if (busy) return
    setSaved(false)
    setEditing((open) => !open)
  }

  return <div className="garden-editor">
    <button ref={editButton} type="button" className="bank-button" onClick={toggleEditor}
      aria-expanded={editing} aria-controls={editorId} aria-disabled={busy}
      aria-describedby={`garden-${garden.id}`}>{t('actions.editGarden')}</button>
    <div id={editorId}>
      {editing && <GardenForm garden={garden} token={token} onSignOut={onSignOut} onBusyChange={setBusy}
        onCancel={closeEditor} onSaved={(updatedGarden) => {
          onSaved(updatedGarden)
          closeEditor()
          setSaved(true)
        }} />}
    </div>
    {saved && <p className="flow-notice" role="status">{t('garden.saved')}</p>}
  </div>
}
