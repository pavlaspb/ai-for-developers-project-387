import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import { BookingsApi, MeetingTypesApi, ResponseError } from '../.generated/sdk'
import App from './App.tsx'

const intro = {
  title: 'Знакомство',
  description: 'Вводный звонок',
  durationMinutes: 45,
} as const
const id = '07a53ea6-17ce-4d19-8fd0-941ff195a9b2'

afterEach(() => {
  cleanup()
  vi.useRealTimers()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  window.history.replaceState(null, '', '/')
})

const call = {
  id: 'c9f612b6-d3ac-4dd3-8b4a-027038d0b8ec',
  meetingTypeId: id,
  start: new Date('2027-03-05T09:00:00Z'),
  end: new Date('2027-03-05T09:30:00Z'),
  guestName: 'Лиса',
  title: 'Знакомство',
}
const next = {
  ...call, id: '7bbe91df-731a-44fc-b8b3-6b2e222ed71a', guestName: 'Волк',
  start: call.end, end: new Date('2027-03-05T10:00:00Z'),
}

const schedule = {
  serverNow: new Date('2027-03-05T09:15:00Z'),
  ownerTimeZone: 'Europe/Belgrade',
  bookings: [call],
}

function openSchedule() {
  window.history.replaceState(null, '', '/admin')
  render(<App />)
  screen.getByRole('tab', { name: 'Встречи', selected: true })
}

test('встречи в Белграде загружаются при открытии, возврате и ручном обновлении', async () => {
  vi.spyOn(BookingsApi.prototype, 'listBookings')
    .mockRejectedValueOnce(new Error())
    .mockResolvedValueOnce({ ...schedule, bookings: [] })
    .mockResolvedValueOnce(schedule)
    .mockRejectedValueOnce(new Error())
    .mockResolvedValueOnce({ ...schedule, bookings: [] })
  openSchedule()
  screen.getByText(/при перезапуске/i)
  await screen.findByText('Не удалось загрузить встречи')
  fireEvent.click(screen.getByRole('button', { name: 'Повторить' }))
  await screen.findByText('Предстоящих встреч нет')
  fireEvent.focus(window)
  await screen.findByText('Лиса')
  screen.getByText(/Europe\/Belgrade/)
  screen.getByRole('heading', { name: /5 марта 2027/ })
  screen.getByText('10:00–10:30')
  screen.getByText('Знакомство')
  fireEvent.change(screen.getByRole('searchbox'), { target: { value: 'лис' } })
  fireEvent.click(screen.getByRole('button', { name: 'Обновить' }))
  await screen.findByText('Не удалось загрузить встречи')
  fireEvent.click(screen.getByRole('button', { name: 'Повторить' }))
  await screen.findByText('Предстоящих встреч нет')
  screen.getByDisplayValue('')
})

test.each([
  { cause: 'кнопка «Обновить»', reload: () => fireEvent.click(screen.getByRole('button', { name: 'Обновить' })) },
  { cause: 'возврат фокуса', reload: () => fireEvent.focus(window) },
  { cause: 'возврат видимости', reload: () => fireEvent(document, new Event('visibilitychange')) },
  {
    cause: 'возврат на вкладку встреч',
    reload: async () => {
      vi.spyOn(MeetingTypesApi.prototype, 'listMeetingTypes').mockResolvedValue([])
      fireEvent.click(screen.getByRole('tab', { name: 'Типы встреч' }))
      await screen.findByText('Типов встреч пока нет')
      fireEvent.click(screen.getByRole('tab', { name: 'Встречи' }))
    },
  },
])('$cause сбрасывает поиск и показывает новую встречу', async ({ reload }) => {
  vi.spyOn(BookingsApi.prototype, 'listBookings')
    .mockResolvedValueOnce(schedule)
    .mockResolvedValueOnce({ ...schedule, bookings: [call, next] })
  openSchedule()
  const search = await screen.findByRole('searchbox', { name: 'Поиск по имени гостя' })
  fireEvent.change(search, { target: { value: 'лис' } })
  await reload()
  await screen.findByText('Волк')
  screen.getByText('Лиса')
  screen.getByDisplayValue('')
})

test('поиск по части имени и псевдонима сохраняет порядок встреч и скрывает пустые даты', async () => {
  const bookings = [
    call,
    {
      ...call, id: '224854e4-683a-4049-b30d-c58093353b2d', guestName: 'Олег',
      start: new Date('2027-03-08T09:00:00Z'), end: new Date('2027-03-08T09:30:00Z'),
    },
    {
      ...call, id: '44e70e97-b50e-4067-b39b-e94bbd72fd28', guestName: 'Борис',
      start: new Date('2027-03-09T09:00:00Z'), end: new Date('2027-03-09T09:30:00Z'),
    },
  ]
  vi.spyOn(BookingsApi.prototype, 'listBookings').mockResolvedValue({ ...schedule, bookings })
  openSchedule()
  await screen.findByText('Олег')
  const search = screen.getByRole('searchbox', { name: 'Поиск по имени гостя' })
  fireEvent.change(search, { target: { value: '  иС  ' } })

  const days = screen.getAllByRole('heading', { level: 2 })
  expect(days).toHaveLength(2)
  expect(days[0].textContent).toContain('5 марта 2027')
  expect(days[1].textContent).toContain('9 марта 2027')
  const meetings = screen.getAllByRole('listitem')
  expect(meetings).toHaveLength(2)
  within(meetings[0]).getByText('Лиса')
  within(meetings[1]).getByText('Борис')
})

test.each([
  { guestName: 'ΚΩΣΤΑΣ', queries: ['ΚΩΣ', 'κως', '  κωσ  '] },
  { guestName: 'Roſa', queries: ['S', 's'] },
  { guestName: 'Rosa', queries: ['ſ'] },
])('поиск находит $guestName без учёта регистра и ищет спецсимволы буквально', async ({ guestName, queries }) => {
  const bookings = [
    call,
    { ...next, guestName },
    { ...next, id: '224854e4-683a-4049-b30d-c58093353b2d', guestName: 'А.*Б' },
  ]
  vi.spyOn(BookingsApi.prototype, 'listBookings').mockResolvedValue({ ...schedule, bookings })
  openSchedule()
  await screen.findByText(guestName)
  const search = screen.getByRole('searchbox', { name: 'Поиск по имени гостя' })

  for (const value of queries) {
    fireEvent.change(search, { target: { value } })
    screen.getByText(guestName)
    expect(screen.queryByText('Лиса')).toBeNull()
    expect(screen.queryByText('А.*Б')).toBeNull()
  }

  fireEvent.change(search, { target: { value: '.*' } })
  screen.getByText('А.*Б')
  expect(screen.queryByText(guestName)).toBeNull()
  expect(screen.queryByText('Лиса')).toBeNull()
})

test('очистка, пустой запрос и пробелы возвращают всё расписание без обращений к API', async () => {
  const list = vi.spyOn(BookingsApi.prototype, 'listBookings').mockResolvedValue(schedule)
  const get = vi.spyOn(BookingsApi.prototype, 'getBooking')
  openSchedule()
  const search = await screen.findByRole('searchbox', { name: 'Поиск по имени гостя' })
  for (const value of ['   ', '']) {
    fireEvent.change(search, { target: { value: 'Волк' } })
    expect(screen.queryByText('Лиса')).toBeNull()
    fireEvent.change(search, { target: { value } })
    screen.getByText('Лиса')
  }
  fireEvent.change(search, { target: { value: 'Волк' } })
  fireEvent.click(screen.getByRole('button', { name: 'Очистить поиск' }))
  screen.getByDisplayValue('')
  screen.getByText('Лиса')
  expect(list).toHaveBeenCalledTimes(1)
  expect(get).not.toHaveBeenCalled()
})

async function openTypes() {
  vi.spyOn(BookingsApi.prototype, 'listBookings').mockResolvedValue(schedule)
  vi.spyOn(MeetingTypesApi.prototype, 'listMeetingTypes').mockResolvedValue([])
  openSchedule()
  fireEvent.click(screen.getByRole('tab', { name: 'Типы встреч' }))
  await screen.findByText('Типов встреч пока нет')
}

function fillForm(title: string, description: string) {
  fireEvent.change(screen.getByLabelText('Название'), { target: { value: title } })
  fireEvent.change(screen.getByLabelText('Описание'), { target: { value: description } })
  fireEvent.click(screen.getByRole('radio', { name: '45 минут' }))
  fireEvent.click(screen.getByRole('button', { name: 'Создать тип встречи' }))
}

test('владелец создаёт тип встречи через SDK и копирует прямую ссылку', async () => {
  const create = vi.spyOn(MeetingTypesApi.prototype, 'createMeetingType').mockResolvedValue({ id, ...intro })
  const writeText = vi.fn().mockResolvedValue(undefined)
  vi.stubGlobal('navigator', { clipboard: { writeText } })
  await openTypes()

  fillForm(' Знакомство ', ' Вводный звонок ')
  await screen.findByRole('heading', { name: 'Знакомство' })
  expect(create).toHaveBeenCalledWith({ newMeetingType: intro })
  screen.getByRole('tab', { name: 'Типы встреч', selected: true })
  fireEvent.click(screen.getByRole('button', { name: 'Скопировать ссылку' }))
  await screen.findByText('Ссылка скопирована')
  expect(writeText).toHaveBeenCalledWith(window.location.origin + '/book/' + id)
})

test('форма сохраняет ввод и показывает ошибки у полей при проверке и дубликате', async () => {
  const duplicate = {
    code: 'MEETING_TYPE_ALREADY_EXISTS',
    fields: { title: 'Тип встречи с таким названием и длительностью уже есть.' },
  }
  const create = vi.spyOn(MeetingTypesApi.prototype, 'createMeetingType')
    .mockRejectedValue(new ResponseError(Response.json(duplicate, { status: 409 })))
  await openTypes()

  fillForm('  ', 'я'.repeat(501))
  screen.getByText('Введите название от 1 до 100 символов.')
  screen.getByText('Введите описание от 1 до 500 символов.')
  expect(create).not.toHaveBeenCalled()
  fillForm(' Знакомство ', 'Другой звонок')
  await screen.findByText(duplicate.fields.title)
  expect((screen.getByLabelText('Название') as HTMLInputElement).value).toBe(' Знакомство ')
  screen.getByDisplayValue('Другой звонок')
  screen.getByRole('radio', { name: '45 минут', checked: true })
})

const details = { ...call, guestEmail: 'fox@example.org', comment: 'Вопрос' }

test('поиск не учитывает название встречи, почту и комментарий даже после просмотра деталей', async () => {
  vi.spyOn(BookingsApi.prototype, 'listBookings').mockResolvedValue(schedule)
  vi.spyOn(BookingsApi.prototype, 'getBooking').mockResolvedValue(details)
  openSchedule()
  fireEvent.click(await screen.findByRole('button', { name: 'Подробнее' }))
  await screen.findByText('fox@example.org')
  const search = screen.getByRole('searchbox', { name: 'Поиск по имени гостя' })
  for (const value of ['Знакомство', 'fox', 'Вопрос']) {
    fireEvent.change(search, { target: { value } })
    screen.getByText('Встреч с таким именем гостя не найдено')
    expect(screen.queryByText('Предстоящих встреч нет')).toBeNull()
    expect(screen.queryByRole('listitem')).toBeNull()
  }
})

test('сбой деталей не скрывает список, повтор раскрывает контакты, а 404 обновляет встречи', async () => {
  vi.spyOn(BookingsApi.prototype, 'listBookings')
    .mockResolvedValueOnce(schedule)
    .mockResolvedValueOnce({ ...schedule, bookings: [] })
  const missing = { code: 'BOOKING_NOT_FOUND', message: 'Запись не найдена' }
  const get = vi.spyOn(BookingsApi.prototype, 'getBooking')
    .mockRejectedValueOnce(new Error())
    .mockResolvedValueOnce(details)
    .mockRejectedValueOnce(new ResponseError(Response.json(missing, { status: 404 })))
  openSchedule()
  const search = await screen.findByRole('searchbox', { name: 'Поиск по имени гостя' })
  fireEvent.change(search, { target: { value: 'лис' } })
  expect(get).not.toHaveBeenCalled()
  fireEvent.click(screen.getByText('Подробнее'))
  await screen.findByText('Не удалось загрузить детали')
  screen.getByText('Лиса')
  fireEvent.click(screen.getByText('Повторить'))
  await screen.findByText('fox@example.org')
  screen.getByText('Вопрос')
  screen.getByDisplayValue('лис')
  fireEvent.click(screen.getByText('Скрыть'))
  fireEvent.click(screen.getByText('Подробнее'))
  await screen.findByText('Предстоящих встреч нет')
  screen.getByDisplayValue('')
  expect(screen.queryByText('Лиса')).toBeNull()
})

test('при ходе времени поиск сохраняется, начавшаяся встреча помечается и в конце исчезает', async () => {
  vi.useFakeTimers()
  const list = vi.spyOn(BookingsApi.prototype, 'listBookings').mockResolvedValue({
    ...schedule, serverNow: new Date('2027-03-05T08:59:59.999Z'), bookings: [call, next],
  })
  openSchedule()
  await act(async () => { await vi.advanceTimersByTimeAsync(0) })
  fireEvent.change(screen.getByRole('searchbox'), { target: { value: ' иС ' } })
  screen.getByText('Лиса')
  expect(screen.queryByText('Сейчас')).toBeNull()

  act(() => { vi.advanceTimersByTime(1) })
  screen.getByDisplayValue(' иС ', { trim: false })
  within(screen.getByRole('listitem')).getByText('Сейчас')
  screen.getByText('Лиса')

  act(() => { vi.advanceTimersByTime(30 * 60_000) })
  screen.getByDisplayValue(' иС ', { trim: false })
  screen.getByText('Встреч с таким именем гостя не найдено')
  expect(screen.queryByRole('listitem')).toBeNull()
  expect(screen.queryByRole('heading', { level: 2 })).toBeNull()

  act(() => { vi.advanceTimersByTime(30 * 60_000) })
  screen.getByDisplayValue(' иС ', { trim: false })
  screen.getByText('Предстоящих встреч нет')
  expect(screen.queryByText('Встреч с таким именем гостя не найдено')).toBeNull()
  expect(list).toHaveBeenCalledTimes(1)
})

test.each([false, true])('в 10:30 статус переходит к соседней встрече, задержка деталей — %s', async late => {
  vi.useFakeTimers()
  vi.spyOn(BookingsApi.prototype, 'listBookings').mockResolvedValue({
    ...schedule, serverNow: new Date('2027-03-05T09:29:59.999Z'), bookings: [call, next],
  })
  let finish!: () => void
  const pending = new Promise<typeof details>(resolve => { finish = () => resolve(details) })
  vi.spyOn(BookingsApi.prototype, 'getBooking').mockReturnValue(pending)
  openSchedule()
  await act(async () => { await vi.advanceTimersByTimeAsync(0) })
  const [first, second] = screen.getAllByRole('listitem')
  within(first).getByText('Сейчас')
  expect(within(second).queryByText('Сейчас')).toBeNull()
  fireEvent.click(within(first).getByText('Подробнее'))
  if (!late) {
    await act(async () => { finish() })
    screen.getByText('fox@example.org')
  }
  act(() => { vi.advanceTimersByTime(1) })
  if (late) await act(async () => { finish() })
  expect(screen.queryByText('Лиса')).toBeNull()
  expect(screen.queryByText('fox@example.org')).toBeNull()
  within(screen.getByRole('listitem')).getByText('Сейчас')
  screen.getByText('Волк')
  act(() => { vi.advanceTimersByTime(30 * 60_000) })
  screen.getByText('Предстоящих встреч нет')
})
