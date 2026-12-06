import { useLayoutEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { apiRequest } from '../lib/api.js'
import ActionNotice from './ActionNotice.jsx'

function focusField(element) {
  element?.focus()
}

export default function QuantityEditor({ path, quantity, quantityLabel, editLabel, removeLabel, token, disabled, onBusyChange,
  onSignOut, onChanged, onEmptied, emptyLabel, allowIncrease = false }) {
  const { t } = useTranslation()
  const [edit, setEdit] = useState(null)
  const [feedback, setFeedback] = useState(null)
  const [saving, setSaving] = useState(false)
  const editor = useRef(null)
  const returnFocus = useRef(null)
  const countLabel = (count) => t(quantityLabel, { count })
  const maximum = allowIncrease ? 2147483647 : (edit?.before ?? quantity) - 1

  useLayoutEffect(() => {
    if (!edit && returnFocus.current && !disabled) {
      const target = editor.current?.querySelector(returnFocus.current) ?? editor.current
      returnFocus.current = null
      target?.focus()
    }
  }, [disabled, edit])

  function startEdit(removeAll = false) {
    returnFocus.current = removeAll ? '.quantity-remove-button' : '.quantity-edit-button'
    setFeedback(null)
    setEdit(removeAll ? { before: quantity, after: 0, removeAll } : { before: quantity, value: String(quantity) })
  }

  function cancel() {
    setEdit(null)
    setFeedback(null)
  }

  function review(event) {
    event.preventDefault()
    if (disabled) return
    if (edit.before !== quantity) {
      setEdit(null)
      setFeedback('flow.quantityChanged')
      return
    }
    const after = Number(edit.value)
    if (edit.value === '' || !Number.isInteger(after) || after < 0 || after > maximum || after === edit.before) {
      setFeedback(allowIncrease ? 'flow.seedQuantityInvalid' : 'flow.quantityInvalid')
      return
    }
    setFeedback(null)
    setEdit({ ...edit, after })
  }

  async function confirm() {
    if (disabled) return
    if (edit.before !== quantity) {
      setEdit(null)
      setFeedback('flow.quantityChanged')
      return
    }
    setSaving(true)
    onBusyChange(true)
    setFeedback(null)
    try {
      const record = await apiRequest(path + '/quantity', {
        token,
        method: 'PUT',
        body: { expectedQuantity: edit.before, quantity: edit.after },
      })
      onChanged(record)
      if (edit.after === 0) onEmptied?.()
      setEdit(null)
      setFeedback('flow.quantitySaved')
    } catch (failure) {
      if (failure.status === 401) onSignOut(true, token)
      else if (failure.status === 409) {
        try {
          onChanged(await apiRequest(path, { token }))
          setEdit(null)
          setFeedback('flow.quantityChanged')
        } catch (refreshFailure) {
          if (refreshFailure.status === 401) onSignOut(true, token)
          else setFeedback('flow.quantityRefreshError')
        }
      } else setFeedback('flow.quantitySaveError')
    } finally {
      onBusyChange(false)
      setSaving(false)
    }
  }

  return <div ref={editor} tabIndex={-1} className="quantity-editor" aria-busy={saving}>
    {edit === null ? <div className="quantity-line">
      <strong>{quantity === 0 && emptyLabel ? t(emptyLabel) : countLabel(quantity)}</strong>
      {(allowIncrease || quantity > 0) && <div className="quantity-buttons">
        <button type="button" className="bank-button quantity-edit-button" disabled={disabled}
          onClick={() => startEdit()}>{t(editLabel)}</button>
        {quantity > 0 && <button type="button" className="bank-button quantity-remove-button" disabled={disabled}
          onClick={() => startEdit(true)}>{t(removeLabel)}</button>}
      </div>}
    </div> : edit.after === undefined ? <form className="quantity-form" onSubmit={review} noValidate>
      <label>{t(allowIncrease ? 'flow.finalQuantity' : 'flow.quantityToKeep')}
        <input type="number" min="0" max={maximum} step="1" value={edit.value} disabled={disabled}
          ref={focusField}
          onChange={(event) => setEdit({ ...edit, value: event.target.value })} />
      </label>
      <div className="quantity-buttons">
        <button type="submit" className="bank-button bank-button-primary" disabled={disabled}>{t('flow.reviewQuantity')}</button>
        <button type="button" className="bank-button" disabled={disabled} onClick={cancel}>{t('flow.cancelQuantity')}</button>
      </div>
    </form> : <div className="quantity-review">
      <p role="status">
        <strong>{countLabel(edit.before)} → {countLabel(edit.after)}</strong>
        {edit.after < edit.before && <span>{t('flow.quantityDeduction', {
          count: edit.before - edit.after, quantity: countLabel(edit.before - edit.after),
        })}</span>}
      </p>
      <div className="quantity-buttons">
        {edit.removeAll && <button type="button" className="bank-button" disabled={disabled} ref={focusField}
          onClick={cancel}>{t('flow.cancelQuantity')}</button>}
        <button type="button" className="bank-button bank-button-primary" disabled={disabled}
          ref={edit.removeAll ? undefined : focusField}
          onClick={confirm}>{t(saving ? 'actions.saving' : edit.removeAll ? removeLabel : 'flow.confirmQuantity')}</button>
        {!edit.removeAll && <button type="button" className="bank-button" disabled={disabled} onClick={() => {
          setEdit({ before: edit.before, value: edit.value })
          setFeedback(null)
        }}>{t('flow.backToQuantity')}</button>}
      </div>
    </div>}
    <ActionNotice>{feedback === 'flow.quantitySaved' && t(feedback)}</ActionNotice>
    {feedback && feedback !== 'flow.quantitySaved' &&
      <p className="quantity-feedback" role="status">{t(feedback, { max: maximum })}</p>}
  </div>
}
