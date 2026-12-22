import { useEffect, useRef, useState, type SubmitEvent } from 'react'
import type { BookingConfirmation, MeetingType, Slot, ValidationError } from '../.generated/sdk'
import type { useBooking } from './useBooking'

const date = new Intl.DateTimeFormat('ru', { day: 'numeric', month: 'long', year: 'numeric' })
const time = new Intl.DateTimeFormat('ru', { hour: '2-digit', minute: '2-digit' })

type Summary = Pick<BookingConfirmation, 'title' | 'start' | 'end'>

export function BookingSummary({ title, start, end }: Summary) {
  const summary = useRef<HTMLDivElement>(null)
  const timestamp = start.getTime()
  useEffect(() => {
    summary.current?.focus()
    summary.current?.scrollIntoView?.({ block: 'start' })
  }, [timestamp])

  return (
    <div className="booking-summary" tabIndex={-1} ref={summary}>
      <h2>{title}</h2>
      <p>{date.format(start)}</p>
      <strong>{time.format(start)}–{time.format(end)}</strong>
      <p>{time.resolvedOptions().timeZone}</p>
    </div>
  )
}

const slotErrors = new Set([
  'SLOT_BUSY', 'SLOT_STARTED', 'TOO_SOON', 'OUTSIDE_WINDOW', 'OUTSIDE_WORKING_HOURS', 'OFF_GRID',
])

function validEmail(email: string) {
  const [local, domain, extra] = email.split('@')
  if (extra !== undefined || !domain?.includes('.') || [...email].length > 254) return false
  const atom = /^[\p{L}\p{N}!#$%&'*+/=?^_`{|}~-]+$/u
  const label = /^[\p{L}\p{N}](?:[\p{L}\p{N}-]{0,61}[\p{L}\p{N}])?$/u
  return local.split('.').every(part => atom.test(part)) && domain.split('.').every(part => label.test(part))
}

type Props = {
  type: MeetingType
  slot?: Slot
  booking: ReturnType<typeof useBooking>
  calendarReady: boolean
  reason?: string
  onInvalidSlot: (message: string) => void
}

export default function BookingForm({ type, slot, booking, calendarReady, reason, onInvalidSlot }: Props) {
  const [errors, setErrors] = useState<ValidationError['fields']>({})

  const canSubmit = !booking.pending && (calendarReady || booking.retrying)

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!slot || !canSubmit) return
    const values = new FormData(event.currentTarget)
    const guestName = String(values.get('guestName')).trim()
    const guestEmail = String(values.get('guestEmail')).trim()
    const comment = String(values.get('comment')).trim()
    const fields: ValidationError['fields'] = {}
    if (!guestName || [...guestName].length > 100) fields.guestName = 'Введите имя от 1 до 100 символов.'
    if (!validEmail(guestEmail)) {
      fields.guestEmail = 'Введите email до 254 символов, например fox@example.org.'
    }
    if ([...comment].length > 500) fields.comment = 'Сократите комментарий до 500 символов.'
    setErrors(fields)
    if (Object.keys(fields).length) return
    const rejection = await booking.submit({
      meetingTypeId: type.id, start: slot.start, guestName, guestEmail, comment: comment || undefined,
    })
    if (rejection?.code === 'VALIDATION_ERROR') {
      const { guestName, guestEmail, comment, ...other } = rejection.fields
      setErrors({ guestName, guestEmail, comment, body: Object.values(other).join(' ') })
    } else if (rejection && slotErrors.has(rejection.code)) {
      onInvalidSlot(rejection.message)
    } else if (rejection && rejection.code !== 'UNKNOWN') {
      setErrors({ body: rejection.message })
    }
  }

  return (
    <form className="guest-layout" aria-label="Запись на звонок" noValidate onSubmit={submit} onChange={booking.resetAttempt}>
      <div>
        {slot ? <BookingSummary title={type.title} {...slot} /> : <h2>Выберите время в календаре</h2>}
        <p>
          Это учебный календарь. Любой, кто откроет страницу владельца, сможет увидеть данные записи.
          Используйте вымышленные имя и адрес электронной почты. Не указывайте личные данные в комментарии.
        </p>
      </div>
      <div className="booking-fields">
        <h2>Ваши данные</h2>
        <label htmlFor="guestName">Имя или псевдоним</label>
        <input id="guestName" name="guestName" required disabled={booking.pending}
          aria-invalid={!!errors.guestName} aria-describedby={errors.guestName ? 'guestName-error' : undefined} />
        {errors.guestName && <p role="alert" id="guestName-error">{errors.guestName}</p>}
        <label htmlFor="guestEmail">Email</label>
        <input type="email" id="guestEmail" name="guestEmail" required disabled={booking.pending}
          aria-invalid={!!errors.guestEmail} aria-describedby={errors.guestEmail ? 'guestEmail-error' : undefined} />
        {errors.guestEmail && <p role="alert" id="guestEmail-error">{errors.guestEmail}</p>}
        <label htmlFor="comment">Комментарий (необязательно)</label>
        <textarea id="comment" name="comment" rows={3} disabled={booking.pending}
          aria-invalid={!!errors.comment} aria-describedby={errors.comment ? 'comment-error' : undefined} />
        {errors.comment && <p role="alert" id="comment-error">{errors.comment}</p>}
        {reason && <p role="alert">{reason}</p>}
        {booking.retrying && <p role="alert">Не удалось проверить, создана ли запись</p>}
        {errors.body && <p role="alert">{errors.body}</p>}
        <button className="action" disabled={!slot || !canSubmit}>
          {booking.pending ? 'Подтверждаем…' : booking.retrying ? 'Повторить' : 'Подтвердить запись'}
        </button>
      </div>
    </form>
  )
}
