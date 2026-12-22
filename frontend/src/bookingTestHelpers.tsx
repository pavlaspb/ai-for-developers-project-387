import { fireEvent, render, screen, within } from '@testing-library/react'
import { vi } from 'vitest'
import { GuestCalendarApi, type BookingWindow, type MeetingType } from '../.generated/sdk'
import App from './App'

export const intro: MeetingType = {
  id: '07a53ea6-17ce-4d19-8fd0-941ff195a9b2',
  title: 'Знакомство',
  description: 'Вводный звонок',
  durationMinutes: 30,
}

export function mockGuestCalendar(calendar: BookingWindow) {
  window.history.replaceState(null, '', '/book/' + intro.id)
  vi.spyOn(GuestCalendarApi.prototype, 'getMeetingType').mockResolvedValue(intro)
  return vi.spyOn(GuestCalendarApi.prototype, 'listSlots').mockResolvedValue(calendar)
}

export async function openBooking() {
  render(<App />)
  fireEvent.click(await screen.findByRole('button', { name: '10:00–10:30' }))
  return within(screen.getByRole('form', { name: 'Запись на звонок' }))
}
