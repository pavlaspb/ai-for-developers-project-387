import { useEffect, useState } from 'react'
import { ResponseError, type BookingWindow, type MeetingType, type Slot } from '../.generated/sdk'
import { guestCalendarApi } from './api'
import BookingForm, { BookingSummary } from './BookingForm'
import { useBooking } from './useBooking'
import './GuestCalendar.css'

const fullDate = new Intl.DateTimeFormat('ru', { day: 'numeric', month: 'long', year: 'numeric' })
const weekday = new Intl.DateTimeFormat('ru', { weekday: 'short' })
const month = new Intl.DateTimeFormat('ru', { month: 'short' })
const time = new Intl.DateTimeFormat('ru', { hour: '2-digit', minute: '2-digit' })

const slotMessages = {
  AVAILABLE: undefined,
  BUSY: { label: 'Занято', reason: 'Это время уже заняли, выберите другое' },
  TOO_SOON: { label: 'Меньше часа', reason: 'Записаться можно минимум за час до начала' },
}

function localDay(date: Date) {
  return new Date(date).setHours(0, 0, 0, 0)
}

function groupByDay(calendar: BookingWindow) {
  const days = new Map<number, Slot[]>()
  let cursor = new Date(localDay(calendar.windowStart))
  while (cursor < calendar.windowEnd) {
    days.set(cursor.getTime(), [])
    // Местная полночь при переводе часов может стать 01:00 только на один день.
    cursor = new Date(cursor.getFullYear(), cursor.getMonth(), cursor.getDate() + 1)
  }
  for (const slot of calendar.slots) days.get(localDay(slot.start))?.push(slot)
  return days
}

type Calendar = {
  type: MeetingType
  hasAvailable: boolean
  days: Map<number, Slot[]>
}

export default function GuestCalendar({ id }: { id: string }) {
  const booking = useBooking()
  const [calendar, setCalendar] = useState<Calendar>()
  const [day, setDay] = useState<number>()
  const [form, setForm] = useState<{ slot?: Slot, reason?: string }>()

  const [status, setStatus] = useState<'loading' | 'ready' | 'missing' | 'error'>('loading')
  const [revision, setRevision] = useState(0)
  function refresh() {
    setStatus('loading')
    setRevision(value => value + 1)
  }

  useEffect(() => {
    if (booking.pending || booking.confirmation) return
    function onReturn() {
      if (document.visibilityState === 'visible') refresh()
    }
    document.addEventListener('visibilitychange', onReturn)
    return () => document.removeEventListener('visibilitychange', onReturn)
  }, [booking.pending, booking.confirmation])

  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    Promise.all([
      guestCalendarApi.getMeetingType({ id }, { signal }),
      guestCalendarApi.listSlots({ id }, { signal }),
    ]).then(([type, result]) => {
      if (signal.aborted) return
      const first = result.slots.find(slot => slot.status === 'AVAILABLE')
      const days = groupByDay(result)
      setStatus('ready')
      setCalendar({ type, days, hasAvailable: !!first })
      const initial = first ?? result.slots[0]
      setDay(current => current !== undefined && days.get(current)?.length
        ? current : initial && localDay(initial.start))
    }, (error: unknown) => {
      if (signal.aborted) return
      const missing = error instanceof ResponseError && [400, 404].includes(error.response.status)
      setStatus(missing ? 'missing' : 'error')
    })
    return () => controller.abort()
  }, [id, revision])

  if (booking.confirmation) {
    return (
      <main className="catalog booking-confirmation">
        <title>Запись подтверждена — Календарь звонков</title>
        <svg aria-hidden="true" viewBox="0 0 24 24" width="48" height="48">
          <circle cx="12" cy="12" r="10" />
          <path d="m7 12 3 3 7-7" />
        </svg>
        <h1>Запись подтверждена</h1>
        <BookingSummary {...booking.confirmation} />
        <a className="action" href="/book">В каталог</a>
      </main>
    )
  }

  if (!calendar || status === 'missing') {
    return (
      <main className="catalog">
        <title>Выбор времени — Календарь звонков</title>
        {status === 'loading' && <p role="status">Загружаем календарь…</p>}
        {status === 'missing' && <h1>Тип встречи не найден</h1>}
        {status === 'error' && (
          <div role="alert">
            <h1>Не удалось загрузить календарь</h1>
            <button className="action" onClick={refresh}>Повторить</button>
          </div>
        )}
        <a className="back" href="/book">В каталог</a>
      </main>
    )
  }
  const { type, days } = calendar
  const canChoose = !booking.pending && status === 'ready'
  const current = day === undefined ? undefined : days.get(day)?.find(slot =>
    slot.start.getTime() === form?.slot?.start.getTime())
  const selected = current?.status === 'AVAILABLE' ? current : undefined

  function slotError() {
    if (booking.retrying) return
    if (form?.reason || !form?.slot) return form?.reason
    if (!current) return 'Время начала звонка уже наступило.'
    return slotMessages[current.status]?.reason
  }

  function chooseDay(date: number) {
    if (date === day) return
    setDay(date)
    if (form) setForm({})
    booking.resetAttempt()
  }

  function chooseSlot(slot: Slot) {
    if (slot === selected) return
    setForm({ slot })
    booking.resetAttempt()
  }

  function rejectSlot(reason: string) {
    setForm({ reason })
    refresh()
  }

  return (
    <main className="guest-calendar">
      <title>{type.title + ' — Календарь звонков'}</title>
      <a href="/book">← В каталог</a>
      {!calendar.hasAvailable && <p role="status">На ближайшие 14 дней свободного времени нет</p>}
      <div className="guest-layout">
        <section className="guest-details">
          <span className="duration">{type.durationMinutes} минут</span>
          <h1>{type.title}</h1>
          <p>{type.description}</p>
          <div className="guest-toolbar">
            <h2>Выберите дату</h2>
            <button onClick={refresh} disabled={booking.pending || status === 'loading'}>
              {status === 'loading' ? 'Обновляем…' : status === 'error' ? 'Повторить' : 'Обновить'}
            </button>
          </div>
          {status === 'error' && <p role="alert">Не удалось загрузить календарь</p>}
          <div className="guest-days">
            {Array.from(days, ([date, slots]) => (
              <button key={date} aria-label={fullDate.format(date)} aria-pressed={date === day}
                disabled={!canChoose || !slots.length} onClick={() => chooseDay(date)}>
                {weekday.format(date)}
                <strong>{new Date(date).getDate()}</strong>
                {month.format(date)}
              </button>
            ))}
          </div>
          <p>Ваш часовой пояс · <strong>{time.resolvedOptions().timeZone}</strong></p>
        </section>
        {day !== undefined && (
          <section>
            <h2>{fullDate.format(day)}</h2>
            {days.get(day)?.some(slot => slot.status === 'TOO_SOON') && (
              <p>{slotMessages.TOO_SOON.reason}</p>
            )}
            {selected && (
              <p role="status">Выбрано · {time.format(selected.start)}–{time.format(selected.end)}</p>
            )}
            <div className="guest-slots">
              {days.get(day)?.map(slot => (
                <button key={slot.start.getTime()} aria-pressed={selected === slot}
                  disabled={!canChoose || slot.status !== 'AVAILABLE'} onClick={() => chooseSlot(slot)}>
                  {time.format(slot.start)}–{time.format(slot.end)}
                  {slot.status !== 'AVAILABLE' && <small>{slotMessages[slot.status].label}</small>}
                </button>
              ))}
            </div>
          </section>
        )}
      </div>
      {form && (
        <BookingForm type={type} slot={booking.retrying ? form.slot : selected} booking={booking}
          calendarReady={status === 'ready'} reason={slotError()} onInvalidSlot={rejectSlot} />
      )}
    </main>
  )
}
