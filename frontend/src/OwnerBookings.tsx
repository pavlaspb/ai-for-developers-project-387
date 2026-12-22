import { Fragment, useCallback, useEffect, useState } from 'react'
import { ResponseError, type BookingDetails, type OwnerSchedule, type UpcomingBooking } from '../.generated/sdk'
import { bookingsApi } from './api'

type Schedule = OwnerSchedule & { receivedAt: number, now: number }

function guestNamePattern(query: string) {
  const literal = query.trim().replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
  return new RegExp(literal, 'iu')
}

export default function OwnerBookings() {
  const [schedule, setSchedule] = useState<Schedule | 'loading' | 'error'>('loading')
  const [query, setQuery] = useState('')
  const [revision, setRevision] = useState(0)

  const refresh = useCallback(() => setRevision(value => value + 1), [])

  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    bookingsApi.listBookings({ signal }).then(
      result => {
        if (signal.aborted) return
        setQuery('')
        setSchedule({ ...result, receivedAt: performance.now(), now: result.serverNow.getTime() })
      },
      () => { if (!signal.aborted) setSchedule('error') },
    )
    return () => controller.abort()
  }, [revision])

  useEffect(() => {
    function onReturn() {
      if (document.visibilityState === 'visible') refresh()
    }
    window.addEventListener('focus', onReturn)
    document.addEventListener('visibilitychange', onReturn)
    return () => {
      window.removeEventListener('focus', onReturn)
      document.removeEventListener('visibilitychange', onReturn)
    }
  }, [refresh])

  useEffect(() => {
    if (typeof schedule === 'string') return
    const next = schedule.bookings.find(booking => booking.end.getTime() > schedule.now)
    if (!next) return
    const boundary = next.start.getTime() > schedule.now ? next.start : next.end
    function currentTime(result: Schedule) {
      return result.serverNow.getTime() + (performance.now() - result.receivedAt)
    }
    const timer = window.setTimeout(() => {
      setSchedule(previous => previous === schedule ? { ...schedule, now: currentTime(schedule) } : previous)
    }, Math.ceil(boundary.getTime() - currentTime(schedule)))
    return () => window.clearTimeout(timer)
  }, [schedule])

  if (schedule === 'loading') return <p role="status">Загружаем встречи…</p>
  if (schedule === 'error') return (
    <div role="alert">
      <p>Не удалось загрузить встречи</p>
      <button className="copy" onClick={refresh}>Повторить</button>
    </div>
  )

  const timeZone = schedule.ownerTimeZone
  const date = new Intl.DateTimeFormat('ru', { timeZone, dateStyle: 'long' })
  const time = new Intl.DateTimeFormat('ru', { timeZone, timeStyle: 'short' })
  const upcoming = schedule.bookings.filter(booking => booking.end.getTime() > schedule.now)
  const namePattern = guestNamePattern(query)
  const days = new Map<string, UpcomingBooking[]>()
  for (const booking of upcoming) {
    if (!namePattern.test(booking.guestName)) continue
    const day = date.format(booking.start)
    if (!days.has(day)) days.set(day, [])
    days.get(day)?.push(booking)
  }

  return (
    <div className="owner-bookings">
      <div className="schedule-toolbar">
        <p>Время встреч · {timeZone}</p>
        <button className="copy" onClick={refresh}>Обновить</button>
      </div>
      <div className="guest-search">
        <label htmlFor="guest-search">Поиск по имени гостя</label>
        <input type="search" id="guest-search" value={query} onChange={event => setQuery(event.target.value)} />
        <button className="copy" disabled={!query} onClick={() => setQuery('')}>Очистить поиск</button>
      </div>
      {days.size === 0 && (
        <p role="status">{upcoming.length === 0 ? 'Предстоящих встреч нет' : 'Встреч с таким именем гостя не найдено'}</p>
      )}
      {Array.from(days, ([day, bookings]) => (
        <Fragment key={day}>
          <h2>{day}</h2>
          <ul>
            {bookings.map(booking => (
              <li key={booking.id}>
                <div>
                  <strong>{time.format(booking.start)}–{time.format(booking.end)}</strong>
                  {booking.start.getTime() <= schedule.now && <span className="current-call">Сейчас</span>}
                </div>
                <div>
                  <h3>{booking.title}</h3>
                  <p>{booking.guestName}</p>
                </div>
                <Details id={booking.id} refresh={refresh} />
              </li>
            ))}
          </ul>
        </Fragment>
      ))}
    </div>
  )
}

function Details({ id, refresh }: { id: string, refresh: () => void }) {
  const [details, setDetails] = useState<BookingDetails | 'loading' | 'error'>()

  useEffect(() => {
    if (details !== 'loading') return
    const controller = new AbortController()
    const { signal } = controller
    bookingsApi.getBooking({ id }, { signal }).then(
      result => { if (!signal.aborted) setDetails(result) },
      (error: unknown) => {
        if (signal.aborted) return
        if (error instanceof ResponseError && error.response.status === 404) {
          setDetails(undefined)
          refresh()
        } else {
          setDetails('error')
        }
      },
    )
    return () => controller.abort()
  }, [id, details, refresh])

  const expanded = typeof details === 'object'
  return (
    <>
      <button className="copy" disabled={details === 'loading'} aria-expanded={expanded}
        onClick={() => setDetails(expanded ? undefined : 'loading')}>
        {expanded ? 'Скрыть' : details === 'error' ? 'Повторить' : details === 'loading' ? 'Загружаем…' : 'Подробнее'}
      </button>
      {details === 'error' && <p role="alert">Не удалось загрузить детали</p>}
      {expanded && (
        <div className="booking-details">
          <strong>{details.guestEmail}</strong>
          {details.comment && <p>{details.comment}</p>}
        </div>
      )}
    </>
  )
}
