import GuestCalendar from './GuestCalendar'
import OwnerPage from './OwnerPage.tsx'
import MeetingTypeCatalog from './MeetingTypeCatalog.tsx'
import './App.css'

export default function App() {
  const booking = window.location.pathname.match(/^\/book\/([^/]+)$/)
  return (
    <>
      <header>
        <img src="/favicon.svg" width="40" height="40" alt="" />
        Календарь звонков
      </header>
      {booking ? <GuestCalendar id={booking[1]} />
        : window.location.pathname === '/admin' ? <OwnerPage />
        : window.location.pathname === '/book' ? <MeetingTypeCatalog /> : <HomePage />}
    </>
  )
}

function HomePage() {
  return (
    <main>
      <title>Календарь звонков</title>
      <section className="hero">
        <div>
          <h1>Запишитесь <br />на звонок <span>в удобное время</span></h1>
          <p>Выберите тип встречи и свободное время. Без регистрации и лишней переписки.</p>
          <a className="action" href="/book">
            Записаться на звонок
            <svg aria-hidden="true" viewBox="0 0 24 24" width="22" height="22">
              <path d="M4 12h16m-7-7 7 7-7 7" />
            </svg>
          </a>
        </div>
        <img className="illustration" src="/calendar.svg" width="560" height="450" alt="" />
      </section>
      <section className="steps">
        <h2>Как это работает</h2>
        <ol>
          <li>
            <svg aria-hidden="true" viewBox="0 0 24 24">
              <rect x="3" y="3" width="18" height="18" rx="4" />
              <path d="M7.5 8h.1m3.4 0h5.5m-9 4h.1m3.4 0h5.5m-9 4h.1m3.4 0h3" />
            </svg>
            <h3>Выберите тип встречи</h3>
            <p>Сравните описания и длительность звонков в каталоге.</p>
          </li>
          <li>
            <svg aria-hidden="true" viewBox="0 0 24 24">
              <circle cx="12" cy="12" r="9.5" />
              <path d="M12 6.5V12l4 2.5" />
            </svg>
            <h3>Найдите свободное время</h3>
            <p>Выберите день и время в своём часовом поясе.</p>
          </li>
          <li>
            <svg aria-hidden="true" viewBox="0 0 24 24">
              <rect x="3" y="5" width="18" height="16" rx="3" />
              <path d="M7.5 3v4m9-4v4M3 10h18m-12 5 2 2 4-4" />
            </svg>
            <h3>Подтвердите запись</h3>
            <p>Укажите имя и электронную почту, затем подтвердите запись.</p>
          </li>
        </ol>
      </section>
    </main>
  )
}
