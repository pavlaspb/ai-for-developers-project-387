import { useState } from 'react'
import {
  ResponseError, type BookingConfirmation, type NewBooking, type BookingConflict,
  type InvalidSlot, type MeetingTypeNotFound, type ValidationError,
} from '../.generated/sdk'
import { bookingsApi } from './api'

type Rejection = ValidationError | BookingConflict | InvalidSlot | MeetingTypeNotFound
  | { code: 'UNKNOWN', message: string }

export function useBooking() {
  const [confirmation, setConfirmation] = useState<BookingConfirmation>()
  const [pending, setPending] = useState(false)

  const [retryKey, setRetryKey] = useState<string>()

  function resetAttempt() {
    setRetryKey(undefined)
  }

  async function submit(newBooking: NewBooking): Promise<Rejection | undefined> {
    const idempotencyKey = retryKey ?? crypto.randomUUID()
    setPending(true)
    try {
      const result = await bookingsApi.createBooking({ idempotencyKey, newBooking })
      resetAttempt()
      setConfirmation(result)
    } catch (error) {
      if (error instanceof ResponseError && [400, 404, 409].includes(error.response.status)) {
        const body = await error.response.json().catch(() => null)
        if (body?.code) {
          resetAttempt()
          return body
        }
      }
      setRetryKey(idempotencyKey)
      return { code: 'UNKNOWN', message: 'Не удалось проверить, создана ли запись' }
    } finally {
      setPending(false)
    }
  }

  return { confirmation, pending, submit, retrying: !!retryKey, resetAttempt }
}
