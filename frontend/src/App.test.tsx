import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import { MeetingTypesApi } from '../.generated/sdk'
import App from './App.tsx'

afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  window.history.replaceState(null, '', '/')
})

test('главная предлагает гостю записаться на звонок через каталог типов встреч', () => {
  render(<App />)

  screen.getByRole('heading', { level: 1, name: 'Запишитесь на звонок в удобное время' })
  screen.getByText(/без регистрации/i)
  const booking = screen.getByRole('link', { name: 'Записаться на звонок' })
  expect(booking.getAttribute('href')).toBe('/book')
  expect(document.querySelector('a[href="/admin"]')).toBeNull()
  expect(screen.queryByText('Бэкенд')).toBeNull()
})

test('гость может открыть каталог по прямой ссылке и вернуться на главную', async () => {
  const list = vi.spyOn(MeetingTypesApi.prototype, 'listMeetingTypes').mockResolvedValue([])
  window.history.replaceState(null, '', '/book')
  render(<App />)

  screen.getByRole('heading', { level: 1, name: 'Каталог типов встреч' })
  screen.getByText('Загружаем каталог…')
  await screen.findByText('Пока нет доступных типов встреч')
  expect(list).toHaveBeenCalled()
  expect(screen.getByRole('link', { name: 'На главную' }).getAttribute('href')).toBe('/')
})

test('главная объясняет три шага записи по порядку', () => {
  render(<App />)

  screen.getByRole('heading', { name: 'Как это работает' })
  const steps = screen.getAllByRole('listitem')
  expect(steps.map(step => step.textContent)).toEqual([
    expect.stringContaining('Выберите тип встречи'),
    expect.stringContaining('Найдите свободное время'),
    expect.stringContaining('Подтвердите запись'),
  ])
})

test('карточка показывает полное название, описание и длительность из SDK', async () => {
  vi.spyOn(MeetingTypesApi.prototype, 'listMeetingTypes').mockResolvedValue([{
    id: '17d7eb37-b142-475b-a925-3d59c9a9ebdc',
    title: 'Разбор',
    description: 'Обсудим проект и наметим следующие шаги.',
    durationMinutes: 60,
  }])
  window.history.replaceState(null, '', '/book')
  render(<App />)

  await screen.findByRole('heading', { name: 'Разбор' })
  screen.getByText('Обсудим проект и наметим следующие шаги.')
  screen.getByText('60 минут')
  expect(screen.getByRole('link', { name: /Выбрать время/ }).getAttribute('href'))
    .toBe('/book/17d7eb37-b142-475b-a925-3d59c9a9ebdc')
})

test('при сбое гость отличает ошибку от пустого каталога и повторяет загрузку', async () => {
  vi.spyOn(MeetingTypesApi.prototype, 'listMeetingTypes')
    .mockRejectedValueOnce(new Error('Network error'))
    .mockResolvedValue([])
  window.history.replaceState(null, '', '/book')
  render(<App />)

  await screen.findByText('Не удалось загрузить каталог')
  expect(screen.queryByText('Пока нет доступных типов встреч')).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Повторить' }))
  await screen.findByText('Пока нет доступных типов встреч')
  expect(screen.queryByText('Не удалось загрузить каталог')).toBeNull()
})
