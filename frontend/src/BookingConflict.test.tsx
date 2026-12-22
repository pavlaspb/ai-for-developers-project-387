import { cleanup, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import { BookingsApi, ResponseError, type BookingWindow } from '../.generated/sdk'
import { intro, mockGuestCalendar, openBooking } from './bookingTestHelpers'

const first = { start: new Date(2027, 2, 5, 10), end: new Date(2027, 2, 5, 10, 30) }
const next = { start: new Date(2027, 2, 5, 11), end: new Date(2027, 2, 5, 11, 30) }
const calendar: BookingWindow = {
  ownerTimeZone: 'Europe/Belgrade',
  windowStart: new Date('2027-03-05T00:00:00+01:00'),
  windowEnd: new Date('2027-03-19T00:00:00+01:00'),
  slots: [{ ...first, status: 'AVAILABLE' }, { ...next, status: 'AVAILABLE' }],
}
const guest = { guestName: 'Лиса', guestEmail: 'fox@example.org', comment: 'Проект' }

afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  window.history.replaceState(null, '', '/')
})

async function fillBooking() {
  const slots = mockGuestCalendar(calendar)
  await openBooking()
  fireEvent.change(screen.getByLabelText('Имя или псевдоним'), { target: { value: guest.guestName } })
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: guest.guestEmail } })
  fireEvent.change(screen.getByLabelText(/Комментарий/), { target: { value: guest.comment } })
  return slots
}

function submit() {
  fireEvent.click(screen.getByRole('button', { name: 'Подтвердить запись' }))
}

test('пока гость заполнял форму, до начала осталось меньше часа, он сам выбирает и подтверждает другое время', async () => {
  const slots = await fillBooking()
  const message = 'Записаться можно минимум за час до начала'
  const book = vi.spyOn(BookingsApi.prototype, 'createBooking')
    .mockRejectedValueOnce(new ResponseError(Response.json({ code: 'TOO_SOON', message }, { status: 409 })))
    .mockResolvedValueOnce({ id: crypto.randomUUID(), meetingTypeId: intro.id, title: intro.title, ...next })
  slots.mockResolvedValue({
    ...calendar, slots: [{ ...first, status: 'TOO_SOON' }, { ...next, status: 'AVAILABLE' }],
  })
  submit()
  const expired = await screen.findByRole('button', { name: /10:00–10:30.*Меньше часа/, pressed: false })
  expect(expired.hasAttribute('disabled')).toBe(true)
  const form = within(screen.getByRole('form'))
  form.getByText(message)
  for (const value of Object.values(guest)) form.getByDisplayValue(value)
  expect(form.getByRole('button', { name: 'Подтвердить запись' }).hasAttribute('disabled')).toBe(true)
  fireEvent.click(screen.getByRole('button', { name: '11:00–11:30' }))
  form.getByText('11:00–11:30')
  expect(form.queryByText(message)).toBeNull()
  expect(book).toHaveBeenCalledTimes(1)
  submit()
  await screen.findByText('Запись подтверждена')
  const [original, second] = book.mock.calls
  expect(second[0].idempotencyKey).not.toBe(original[0].idempotencyKey)
  expect(second[0].newBooking).toEqual({ meetingTypeId: intro.id, start: next.start, ...guest })
})

test('даже если обновить календарь после конфликта не удалось, повтор загрузки сохраняет дату и все поля', async () => {
  const slots = await fillBooking()
  const message = 'Это время уже заняли, выберите другое'
  vi.spyOn(BookingsApi.prototype, 'createBooking')
    .mockRejectedValueOnce(new ResponseError(Response.json({ code: 'SLOT_BUSY', message }, { status: 409 })))
  slots.mockRejectedValueOnce(new Error('network')).mockResolvedValue({
    ...calendar, slots: [{ ...first, status: 'BUSY' }, { ...next, status: 'AVAILABLE' }],
  })
  submit()
  await screen.findByText('Не удалось загрузить календарь')
  screen.getByText(message)
  expect(screen.getByRole('button', { name: '10:00–10:30', pressed: false }).hasAttribute('disabled')).toBe(true)
  for (const value of Object.values(guest)) screen.getByDisplayValue(value)
  fireEvent.click(screen.getByRole('button', { name: 'Повторить' }))
  await screen.findByRole('button', { name: /10:00–10:30.*Занято/, pressed: false })
  screen.getByRole('button', { name: /^5 марта/, pressed: true })
  screen.getByText(message)
  for (const value of Object.values(guest)) screen.getByDisplayValue(value)
})

test('возврат на вкладку после потери ответа позволяет проверить запись даже после начала звонка', async () => {
  const slots = await fillBooking()
  const book = vi.spyOn(BookingsApi.prototype, 'createBooking')
    .mockRejectedValueOnce(new Error('network'))
    .mockResolvedValueOnce({ id: crypto.randomUUID(), meetingTypeId: intro.id, title: intro.title, ...first })
  submit()
  await screen.findByText('Не удалось проверить, создана ли запись')
  slots.mockResolvedValue({ ...calendar, slots: [{ ...next, status: 'AVAILABLE' }] })
  fireEvent(document, new Event('visibilitychange'))
  await screen.findByRole('button', { name: 'Обновить' })
  expect(screen.queryByRole('button', { name: '10:00–10:30' })).toBeNull()
  expect(screen.queryByText('Это время уже заняли, выберите другое')).toBeNull()
  const form = within(screen.getByRole('form'))
  form.getByText('10:00–10:30')
  fireEvent.click(form.getByRole('button', { name: 'Повторить' }))
  await screen.findByText('Запись подтверждена')
  expect(book.mock.calls[1][0]).toEqual(book.mock.calls[0][0])
})

test.each([
  [409, 'SLOT_STARTED', 'Время начала звонка уже наступило.'],
  [400, 'OUTSIDE_WINDOW', 'Дата за пределами окна записи.'],
  [400, 'OUTSIDE_WORKING_HOURS', 'Выберите будний день с 09:00 до 18:00 по времени Белграда.'],
  [400, 'OFF_GRID', 'Выберите время начала из календаря.'],
] as const)('при %s %s гость видит причину и календарь без прежнего выбора', async (status, code, message) => {
  const slots = await fillBooking()
  vi.spyOn(BookingsApi.prototype, 'createBooking')
    .mockRejectedValueOnce(new ResponseError(Response.json({ code, message }, { status })))
  slots.mockResolvedValue({ ...calendar, slots: [{ ...next, status: 'AVAILABLE' }] })
  submit()
  await screen.findByText(message)
  await screen.findByRole('button', { name: 'Обновить' })
  expect(screen.queryByRole('button', { name: '10:00–10:30' })).toBeNull()
  expect(screen.getByRole('button', { name: 'Подтвердить запись' }).hasAttribute('disabled')).toBe(true)
  screen.getByDisplayValue(guest.comment)
})

test('если при возврате на вкладку выбранное время уже занято, гость видит причину в открытой форме', async () => {
  const slots = await fillBooking()
  slots.mockResolvedValue({ ...calendar, slots: [{ ...first, status: 'BUSY' }, { ...next, status: 'AVAILABLE' }] })
  fireEvent(document, new Event('visibilitychange'))
  await screen.findByText('Занято')
  const form = within(screen.getByRole('form'))
  form.getByText('Это время уже заняли, выберите другое')
  for (const value of Object.values(guest)) form.getByDisplayValue(value)
  expect(form.getByRole('button').hasAttribute('disabled')).toBe(true)
})
