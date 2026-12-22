import { useEffect, useState } from 'react'
import type { MeetingType } from '../.generated/sdk'
import { meetingTypesApi } from './api'

export function useMeetingTypes() {
  const [types, setTypes] = useState<MeetingType[] | 'loading' | 'error'>('loading')

  useEffect(() => {
    if (types !== 'loading') return
    const controller = new AbortController()
    const { signal } = controller
    meetingTypesApi.listMeetingTypes({ signal }).then(
      result => { if (!signal.aborted) setTypes(result) },
      () => { if (!signal.aborted) setTypes('error') },
    )
    return () => controller.abort()
  }, [types])

  return { types, setTypes }
}
