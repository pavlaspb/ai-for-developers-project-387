import { cleanup, fireEvent, screen } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import {
  BookingsApi, FetchError, GuestCalendarApi, ResponseError, type BookingWindow,
} from '../.generated/sdk'
import { intro, mockGuestCalendar, openBooking } from './bookingTestHelpers'

const calendar: BookingWindow = {
  ownerTimeZone: 'Europe/Belgrade',
  windowStart: new Date('2027-03-01T00:00:00+01:00'),
  windowEnd: new Date('2027-03-15T00:00:00+01:00'),
  slots: [
    { start: new Date(2027, 2, 3, 10), end: new Date(2027, 2, 3, 10, 30), status: 'AVAILABLE' },
    { start: new Date(2027, 2, 3, 11), end: new Date(2027, 2, 3, 11, 30), status: 'AVAILABLE' },
  ],
}

afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  window.history.replaceState(null, '', '/')
})

async function loseResponse() {
  mockGuestCalendar(calendar)
  const book = vi.spyOn(BookingsApi.prototype, 'createBooking')
    .mockRejectedValueOnce(new FetchError(new TypeError('Network error')))
  await openBooking()
  fireEvent.change(screen.getByLabelText('Имя или псевдоним'), { target: { value: 'Лиса' } })
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'fox@example.org' } })
  fireEvent.change(screen.getByLabelText(/Комментарий/), { target: { value: 'О проекте' } })
  fireEvent.click(screen.getByRole('button', { name: 'Подтвердить запись' }))
  await screen.findByText('Не удалось проверить, создана ли запись')
  expect(screen.queryByText('Запись подтверждена')).toBeNull()
  expect(screen.queryByText(/Это время уже заняли/)).toBeNull()
  return book
}

test('после потери ответа повтор сохраняет данные и ключ попытки', async () => {
  const book = await loseResponse()
  const { start, end } = calendar.slots[0]
  book.mockResolvedValueOnce({ id: crypto.randomUUID(), meetingTypeId: intro.id, title: intro.title, start, end })
  screen.getByDisplayValue('Лиса')
  screen.getByDisplayValue('fox@example.org')
  screen.getByDisplayValue('О проекте')
  vi.mocked(GuestCalendarApi.prototype.listSlots).mockResolvedValue({
    ...calendar, slots: [{ start, end, status: 'BUSY' }, calendar.slots[1]],
  })
  fireEvent(document, new Event('visibilitychange'))
  await screen.findByRole('button', { name: /10:00–10:30.*Занято/ })
  expect(screen.queryByText(/Это время уже заняли/)).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Повторить' }))
  await screen.findByText('Запись подтверждена')
  expect(book.mock.calls[1][0]).toEqual(book.mock.calls[0][0])
})

test.each(['данных', 'слота'])('после изменения %s нужна новая попытка', async change => {
  const book = await loseResponse()
  const { start, end } = calendar.slots[change === 'слота' ? 1 : 0]
  book.mockResolvedValueOnce({ id: crypto.randomUUID(), meetingTypeId: intro.id, title: intro.title, start, end })
  if (change === 'слота') {
    fireEvent.click(screen.getByRole('button', { name: '11:00–11:30' }))
  } else {
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'fox2@example.org' } })
  }
  fireEvent.click(screen.getByRole('button', { name: 'Подтвердить запись' }))
  await screen.findByText('Запись подтверждена')
  const [first, second] = book.mock.calls
  expect(second[0].idempotencyKey).not.toBe(first[0].idempotencyKey)
  expect(second[0].newBooking.start).toEqual(start)
  expect(second[0].newBooking.guestEmail).toBe(change === 'данных' ? 'fox2@example.org' : 'fox@example.org')
})

test('конфликт ключа при повторе не снимает выбор и не объявляет слот занятым', async () => {
  const book = await loseResponse()
  const conflict = { code: 'IDEMPOTENCY_KEY_REUSED', message: 'С этим ключом уже подтверждена другая запись.' }
  book.mockRejectedValueOnce(new ResponseError(Response.json(conflict, { status: 409 })))
  fireEvent.click(screen.getByRole('button', { name: 'Повторить' }))
  await screen.findByText(conflict.message)
  screen.getByRole('button', { name: '10:00–10:30', pressed: true })
  screen.getByRole('button', { name: 'Подтвердить запись' })
  expect(screen.queryByText(/Это время уже заняли/)).toBeNull()
  expect(screen.queryByText('Не удалось проверить, создана ли запись')).toBeNull()
})
