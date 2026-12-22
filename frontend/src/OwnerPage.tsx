import './OwnerPage.css'
import OwnerBookings from './OwnerBookings'
import { useState, type SubmitEvent } from 'react'
import { NewMeetingTypeDurationMinutesEnum, ResponseError, type MeetingType, type ValidationError } from '../.generated/sdk'
import { meetingTypesApi } from './api'
import { useMeetingTypes } from './useMeetingTypes'

const tabs = ['Встречи', 'Типы встреч']

export default function OwnerPage() {
  const [selected, setSelected] = useState(0)

  return (
    <main className="owner">
      <title>Мой календарь — Календарь звонков</title>
      <h1>Мой календарь</h1>
      <p className="reset-notice">
        При перезапуске сервера каталог и записи удалятся. Старые ссылки на выбор времени перестанут работать.
      </p>
      <div role="tablist" aria-label="Управление календарём">
        {tabs.map((label, index) => (
          <button key={label} role="tab" id={'tab-' + index} aria-selected={index === selected}
            aria-controls="owner-panel" tabIndex={index === selected ? 0 : -1}
            onClick={() => setSelected(index)}
            onKeyDown={event => {
              if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
                setSelected(1 - index)
                document.getElementById('tab-' + (1 - index))?.focus()
              }
            }}>
            {label}
          </button>
        ))}
      </div>
      <section role="tabpanel" id="owner-panel" aria-labelledby={'tab-' + selected}>
        {selected === 0 ? <OwnerBookings /> : <OwnerTypes />}
      </section>
    </main>
  )
}

function OwnerTypes() {
  const { types, setTypes } = useMeetingTypes()

  if (types === 'loading') return <p role="status">Загружаем типы встреч…</p>
  if (types === 'error') return (
    <div role="alert">
      <p>Не удалось загрузить типы встреч</p>
      <button className="action" onClick={() => setTypes('loading')}>Повторить</button>
    </div>
  )
  return (
    <div className="owner-types">
      <CreateType onCreated={created => setTypes([created, ...types])} />
      <section>
        <h2>В каталоге</h2>
        {types.length === 0 ? <p>Типов встреч пока нет</p> : (
          <ul className="meeting-types">
            {types.map(type => (
              <li key={type.id}>
                <h3>{type.title}</h3>
                <span className="duration">{type.durationMinutes} минут</span>
                <p>{type.description}</p>
                <CopyLink id={type.id} />
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}

function CopyLink({ id }: { id: string }) {
  const url = new URL('/book/' + id, window.location.origin).href
  const [state, setState] = useState<'idle' | 'copied' | 'manual'>('idle')

  async function copy() {
    try {
      await navigator.clipboard.writeText(url)
      setState('copied')
    } catch {
      setState('manual')
    }
  }

  return (
    <>
      <button className="copy" onClick={copy}>
        <svg aria-hidden="true" viewBox="0 0 24 24" width="18" height="18">
          <rect x="8" y="8" width="13" height="13" rx="3" />
          <path d="M4 16a2 2 0 0 1-1-2V6a3 3 0 0 1 3-3h8a2 2 0 0 1 2 1" />
        </svg>
        Скопировать ссылку
      </button>
      {state === 'copied' && <span role="status">Ссылка скопирована</span>}
      {state === 'manual' && <p role="status">Скопируйте ссылку вручную — {url}</p>}
    </>
  )
}

const durations = Object.values(NewMeetingTypeDurationMinutesEnum)

function CreateType({ onCreated }: { onCreated: (type: MeetingType) => void }) {
  const [pending, setPending] = useState(false)
  const [errors, setErrors] = useState<ValidationError['fields']>({})

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const values = new FormData(form)
    const title = String(values.get('title')).trim()
    const description = String(values.get('description')).trim()
    const durationMinutes = durations.find(duration => duration === Number(values.get('durationMinutes')))
    const fields: ValidationError['fields'] = {}
    if (!title || [...title].length > 100) fields.title = 'Введите название от 1 до 100 символов.'
    if (!description || [...description].length > 500) fields.description = 'Введите описание от 1 до 500 символов.'
    if (!durationMinutes) fields.durationMinutes = 'Выберите длительность.'
    setErrors(fields)
    if (!durationMinutes || Object.keys(fields).length) return
    setPending(true)
    try {
      const created = await meetingTypesApi.createMeetingType({ newMeetingType: { title, description, durationMinutes } })
      onCreated(created)
      form.reset()
    } catch (error) {
      if (error instanceof ResponseError) {
        const body = await error.response.json().catch(() => null)
        if (body?.code === 'VALIDATION_ERROR' || body?.code === 'MEETING_TYPE_ALREADY_EXISTS') {
          setErrors(body.fields)
          return
        }
      }
      setErrors({ body: 'Не удалось создать тип встречи. Попробуйте ещё раз.' })
    } finally {
      setPending(false)
    }
  }

  return (
    <form onSubmit={submit}>
      <h2>Новый тип встречи</h2>
      <label htmlFor="title">Название</label>
      <input id="title" name="title" placeholder="Например, знакомство" disabled={pending}
        aria-invalid={!!errors.title} aria-describedby={errors.title ? 'title-error' : undefined} />
      {errors.title && <p role="alert" id="title-error">{errors.title}</p>}
      <label htmlFor="description">Описание</label>
      <textarea id="description" name="description" rows={3} placeholder="Что обсудите на звонке?" disabled={pending}
        aria-invalid={!!errors.description} aria-describedby={errors.description ? 'description-error' : undefined} />
      {errors.description && <p role="alert" id="description-error">{errors.description}</p>}
      <fieldset disabled={pending}>
        <legend>Длительность</legend>
        {durations.map(duration => (
          <label key={duration}>
            <input type="radio" name="durationMinutes" value={duration} defaultChecked={duration === 30} />
            {duration} минут
          </label>
        ))}
        {errors.durationMinutes && <p role="alert">{errors.durationMinutes}</p>}
      </fieldset>
      {errors.body && <p role="alert">{errors.body}</p>}
      <button className="action" disabled={pending}>{pending ? 'Создаём…' : 'Создать тип встречи'}</button>
    </form>
  )
}
