import { BookingsApi, Configuration, GuestCalendarApi, MeetingTypesApi } from '../.generated/sdk'

const config = new Configuration({ basePath: '' })
export const meetingTypesApi = new MeetingTypesApi(config)
export const guestCalendarApi = new GuestCalendarApi(config)
export const bookingsApi = new BookingsApi(config)
