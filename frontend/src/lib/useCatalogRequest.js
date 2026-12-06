import { useEffect, useState } from 'react'
import { apiRequest } from './api.js'

export default function useCatalogRequest(path, token, onSignOut) {
  const [request, setRequest] = useState({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    apiRequest(path, { token, signal: controller.signal })
      .then((items) => {
        if (!controller.signal.aborted) setRequest({ status: 'ready', items })
      })
      .catch((error) => {
        if (controller.signal.aborted) return
        if (token && error.status === 401) onSignOut(true, token)
        else setRequest({ status: 'error' })
      })
    return () => controller.abort()
  }, [attempt, onSignOut, path, token])

  function retry() {
    setRequest({ status: 'loading' })
    setAttempt((count) => count + 1)
  }

  return { ...request, retry }
}
