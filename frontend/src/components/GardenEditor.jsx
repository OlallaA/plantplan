import { useLayoutEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import GardenForm from './GardenForm.jsx'
import { apiRequest } from '../lib/api.js'
import ActionNotice from './ActionNotice.jsx'

export default function GardenEditor({ garden, token, onSignOut, onSaved, onDeleted }) {
  const { t } = useTranslation()
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [saved, setSaved] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const [deleteError, setDeleteError] = useState(false)
  const editButton = useRef(null)
  const restoreEditFocus = useRef(false)
  const deleteButton = useRef(null)
  const cancelDeleteButton = useRef(null)
  const editorId = `garden-editor-${garden.id}`
  const confirmationId = `garden-delete-${garden.id}`

  useLayoutEffect(() => {
    if (!editing && !busy && restoreEditFocus.current) {
      restoreEditFocus.current = false
      editButton.current?.focus()
    }
  }, [editing, busy])

  function closeEditor() {
    restoreEditFocus.current = true
    setEditing(false)
  }

  function toggleEditor() {
    if (busy) return
    setSaved(false)
    setEditing((open) => !open)
  }

  function confirmDeletion() {
    setConfirming(true)
    requestAnimationFrame(() => cancelDeleteButton.current?.focus())
  }

  async function deleteGarden(event) {
    event.preventDefault()
    setBusy(true)
    setDeleteError(false)
    try {
      await apiRequest('/gardens/' + garden.id, { method: 'DELETE', token })
      onDeleted(garden.id, garden.name)
    } catch (failure) {
      if (failure.status === 401) onSignOut(true, token)
      else setDeleteError(true)
    } finally {
      setBusy(false)
    }
  }

  return <div className="garden-editor">
    <div className="garden-editor-actions">
      <button ref={editButton} type="button" className="bank-button" onClick={toggleEditor}
        aria-expanded={editing} aria-controls={editorId} disabled={busy || confirming}
        aria-describedby={`garden-${garden.id}`}>{t('actions.editGarden')}</button>
      {onDeleted && !editing && <button ref={deleteButton} type="button" className="bank-button"
        hidden={confirming} aria-controls={confirmationId} aria-expanded={confirming}
        aria-describedby={`garden-${garden.id}`} onClick={confirmDeletion}>{t('actions.deleteGarden')}</button>}
    </div>
    <div id={editorId}>
      {editing && <GardenForm garden={garden} token={token} onSignOut={onSignOut} onBusyChange={setBusy}
        onCancel={closeEditor} onSaved={(updatedGarden) => {
          onSaved(updatedGarden)
          closeEditor()
          setSaved(true)
        }} />}
    </div>
    {confirming && <form id={confirmationId} className="bank-form" onSubmit={deleteGarden}>
      <fieldset disabled={busy}>
        <p>{t('garden.confirmDelete', { name: garden.name })}</p>
        {deleteError && <p className="form-error" role="alert">{t('garden.deleteError')}</p>}
        <div className="flex flex-wrap gap-2">
          <button ref={cancelDeleteButton} type="button" className="bank-button" onClick={() => {
            setConfirming(false)
            setDeleteError(false)
            requestAnimationFrame(() => deleteButton.current?.focus())
          }}>{t('actions.cancel')}</button>
          <button type="submit" className="bank-button bank-button-primary">{t('actions.deleteGarden')}</button>
        </div>
      </fieldset>
    </form>}
    <ActionNotice>{saved && t('garden.saved')}</ActionNotice>
  </div>
}
