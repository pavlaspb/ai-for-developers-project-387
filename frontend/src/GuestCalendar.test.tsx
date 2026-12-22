import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import {
  BookingsApi, GuestCalendarApi, ResponseError,
  type BookingConfirmation, type BookingWindow, type Slot,
} from '../.generated/sdk'
import App from './App'
import { intro, mockGuestCalendar, openBooking } from './bookingTestHelpers'

const slot = (day: number, status: Slot['status']): Slot => ({
  start: new Date(2027, 2, day, 10),
  end: new Date(2027, 2, day, 10, 30),
  status,
})
const calendar: BookingWindow = {
  ownerTimeZone: 'Europe/Belgrade',
  windowStart: new Date('2027-03-01T00:00:00+01:00'),
  windowEnd: new Date('2027-03-15T00:00:00+01:00'),
  slots: [slot(2, 'BUSY'), slot(3, 'AVAILABLE'), slot(4, 'AVAILABLE')],
}

beforeEach(() => {
  mockGuestCalendar(calendar)
})

afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  window.history.replaceState(null, '', '/')
})

test('по прямой ссылке гость видит ближайшую свободную дату и выбирает время', async () => {
  render(<App />)
  await screen.findByRole('heading', { name: 'Знакомство' })
  screen.getByText('Вводный звонок')
  screen.getByText('30 минут')
  screen.getByText(Intl.DateTimeFormat().resolvedOptions().timeZone)
  screen.getByRole('button', { name: /3 марта 2027/, pressed: true })
  expect(screen.getByRole('button', { name: /^1 марта 2027/ }).hasAttribute('disabled')).toBe(true)
  fireEvent.click(screen.getByRole('button', { name: '10:00–10:30', pressed: false }))
  screen.getByRole('button', { name: '10:00–10:30', pressed: true })
  fireEvent.click(screen.getByRole('button', { name: /^2 марта 2027/ }))
  expect(screen.getByRole('button', { name: /Занято/ }).hasAttribute('disabled')).toBe(true)
  expect(GuestCalendarApi.prototype.listSlots).toHaveBeenCalledTimes(1)
})

test.each([[], [slot(1, 'TOO_SOON'), slot(2, 'BUSY')]].map(slots => ({ slots })))(
  'когда свободного времени нет, гость видит причину и ссылку в каталог ($slots.length)',
  async ({ slots }) => {
    vi.mocked(GuestCalendarApi.prototype.listSlots).mockResolvedValue({ ...calendar, slots })
    render(<App />)
    await screen.findByText('На ближайшие 14 дней свободного времени нет')
    expect(screen.getByRole('link', { name: /В каталог/ }).getAttribute('href')).toBe('/book')
    if (!slots.length) {
      expect(screen.queryByRole('button', { pressed: true })).toBeNull()
    } else {
      screen.getByRole('button', { name: /^1 марта/, pressed: true })
      screen.getByText('Записаться можно минимум за час до начала')
      expect(screen.getByRole('button', { name: /10:00–10:30/ }).hasAttribute('disabled')).toBe(true)
    }
  },
)

test('при обновлении и возврате на вкладку открытая дата сохраняется, пока есть интервалы', async () => {
  const list = vi.mocked(GuestCalendarApi.prototype.listSlots)
  render(<App />)
  fireEvent.click(await screen.findByRole('button', { name: /^4 марта/ }))
  list.mockResolvedValue({ ...calendar, slots: [slot(3, 'AVAILABLE'), slot(4, 'BUSY')] })
  fireEvent.click(screen.getByRole('button', { name: 'Обновить' }))
  await screen.findByText('Занято')
  screen.getByRole('button', { name: /^4 марта/, pressed: true })
  list.mockResolvedValue({ ...calendar, slots: [slot(3, 'AVAILABLE')] })
  fireEvent(document, new Event('visibilitychange'))
  await screen.findByRole('button', { name: /^3 марта/, pressed: true })
  expect(list).toHaveBeenCalledTimes(3)
})

test('сбой запроса можно повторить, а при устаревшей ссылке вернуться в каталог', async () => {
  vi.mocked(GuestCalendarApi.prototype.listSlots)
    .mockRejectedValueOnce(new Error('Network error'))
    .mockRejectedValueOnce(new ResponseError(new Response(null, { status: 404 })))
  render(<App />)
  await screen.findByText('Не удалось загрузить календарь')
  fireEvent.click(screen.getByRole('button', { name: 'Повторить' }))
  await screen.findByText('Тип встречи не найден')
  expect(screen.getByRole('link', { name: /В каталог/ }).getAttribute('href')).toBe('/book')
})

test('гость сверяет слот и видит подтверждение только после ответа сервера', async () => {
  let confirm!: (result: BookingConfirmation) => void
  const request = new Promise<BookingConfirmation>(resolve => { confirm = resolve })
  const book = vi.spyOn(BookingsApi.prototype, 'createBooking').mockReturnValue(request)
  const form = await openBooking()
  form.getByText(intro.title)
  form.getByText(/3 марта 2027/)
  form.getByText('10:00–10:30')
  form.getByText(Intl.DateTimeFormat().resolvedOptions().timeZone)
  form.getByText('Это учебный календарь. Любой, кто откроет страницу владельца, сможет увидеть данные записи. '
    + 'Используйте вымышленные имя и адрес электронной почты. Не указывайте личные данные в комментарии.')
  fireEvent.change(form.getByLabelText('Имя или псевдоним'), { target: { value: ' Лиса ' } })
  fireEvent.change(form.getByLabelText('Email'), { target: { value: ' fox@example.org ' } })
  fireEvent.change(form.getByLabelText(/Комментарий/), { target: { value: ' О проекте ' } })
  const submit = form.getByRole('button', { name: 'Подтвердить запись' })
  fireEvent.click(submit)
  expect(submit.hasAttribute('disabled')).toBe(true)
  expect(screen.queryByText('Запись подтверждена')).toBeNull()
  const { start, end } = calendar.slots[1]
  expect(book).toHaveBeenCalledWith({
    idempotencyKey: expect.stringMatching(/^[a-f\d]{8}-(?:[a-f\d]{4}-){3}[a-f\d]{12}$/i),
    newBooking: { meetingTypeId: intro.id, start, guestName: 'Лиса', guestEmail: 'fox@example.org', comment: 'О проекте' },
  })
  confirm({ id: crypto.randomUUID(), meetingTypeId: intro.id, title: intro.title, start, end })
  await screen.findByRole('heading', { name: 'Запись подтверждена' })
  screen.getByText(intro.title)
  screen.getByText(/3 марта 2027/)
  screen.getByText('10:00–10:30')
  screen.getByText(Intl.DateTimeFormat().resolvedOptions().timeZone)
  expect(screen.queryByRole('form')).toBeNull()
  expect(screen.getByRole('link', { name: /В каталог/ }).getAttribute('href')).toBe('/book')
})

test('гость видит ошибку у email с недопустимым доменом до отправки', async () => {
  const book = vi.spyOn(BookingsApi.prototype, 'createBooking').mockReturnValue(new Promise(() => {}))
  const form = await openBooking()
  fireEvent.change(form.getByLabelText('Имя или псевдоним'), { target: { value: 'Лиса' } })
  fireEvent.change(form.getByLabelText('Email'), { target: { value: 'fox@!.org' } })
  fireEvent.click(form.getByRole('button', { name: 'Подтвердить запись' }))
  expect(book).not.toHaveBeenCalled()
  form.getByRole('textbox', { name: 'Email', description: /Введите email/ })
  form.getByDisplayValue('fox@!.org')
})

test('гость исправляет ошибки полей без потери ввода, пробелы в комментарии не отправляются', async () => {
  const book = vi.spyOn(BookingsApi.prototype, 'createBooking').mockResolvedValue({
    id: crypto.randomUUID(), meetingTypeId: intro.id, title: intro.title,
    start: calendar.slots[1].start, end: calendar.slots[1].end,
  })
  const form = await openBooking()
  const name = form.getByLabelText('Имя или псевдоним')
  const email = form.getByLabelText('Email')
  const comment = form.getByLabelText(/Комментарий/)
  const submit = form.getByRole('button', { name: 'Подтвердить запись' })
  fireEvent.change(name, { target: { value: '  ' } })
  fireEvent.change(email, { target: { value: 'fox@example' } })
  fireEvent.change(comment, { target: { value: 'а'.repeat(501) } })
  fireEvent.click(submit)
  form.getByRole('textbox', { name: /Имя/, description: /от 1 до 100/ })
  form.getByRole('textbox', { name: /Email/, description: /Введите email/ })
  form.getByRole('textbox', { name: /Комментарий/, description: /до 500/ })
  form.getByDisplayValue('fox@example')
  form.getByDisplayValue('а'.repeat(501))
  fireEvent.change(name, { target: { value: 'а'.repeat(101) } })
  fireEvent.change(email, { target: { value: 'f'.repeat(243) + '@example.org' } })
  fireEvent.change(comment, { target: { value: '  ' } })
  fireEvent.click(submit)
  expect(book).not.toHaveBeenCalled()
  expect(form.getAllByRole('alert')).toHaveLength(2)
  fireEvent.change(name, { target: { value: ' ' + '🦊'.repeat(100) + ' ' } })
  fireEvent.change(email, { target: { value: 'f'.repeat(242) + '@example.org' } })
  fireEvent.click(submit)
  await screen.findByText('Запись подтверждена')
  expect(book.mock.calls[0][0].newBooking.comment).toBeUndefined()
})

test('при отказе сервера гость видит ошибку поля или причину отказа и сохраняет ввод', async () => {
  const invalid = { code: 'VALIDATION_ERROR', fields: { guestEmail: 'Проверьте email.' } }
  const busy = { code: 'SLOT_BUSY', message: 'Это время уже заняли, выберите другое' }
  vi.spyOn(BookingsApi.prototype, 'createBooking')
    .mockRejectedValueOnce(new ResponseError(Response.json(invalid, { status: 400 })))
    .mockRejectedValueOnce(new ResponseError(Response.json(busy, { status: 409 })))
  const form = await openBooking()
  fireEvent.change(form.getByLabelText('Имя или псевдоним'), { target: { value: 'Лиса' } })
  const email = form.getByLabelText('Email')
  fireEvent.change(email, { target: { value: 'fox@example.org' } })
  const submit = form.getByRole('button', { name: 'Подтвердить запись' })
  fireEvent.click(submit)
  await form.findByRole('textbox', { name: 'Email', description: 'Проверьте email.' })
  fireEvent.change(email, { target: { value: 'fox2@example.org' } })
  fireEvent.click(submit)
  await screen.findByText(busy.message)
  form.getByDisplayValue('Лиса')
  form.getByDisplayValue('fox2@example.org')
  expect(screen.queryByText('Запись подтверждена')).toBeNull()
})
