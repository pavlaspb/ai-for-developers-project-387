import { expect, test } from 'vitest'
import { audit } from './audit.mjs'

function page(head) {
  return `<head>${head}</head><body><div id="root"></div><script type="module" src="/assets/index-test.js"></script></body>`
}

function inspect(head) {
  return audit(page(head), () => 'Календарь звонков')
}

test('описание проверяется в исходном head до выполнения скриптов', () => {
  expect(inspect('').result).toBe('missing')
  expect(inspect('<meta name="description" content="  ">').result).toBe('missing')
  expect(inspect('<meta content="Запись" name="Description">').result).toBe('ok')
})

test('страница ошибки не подтверждает наличие или отсутствие описания', () => {
  expect(() => audit('<h1>Ошибка</h1>')).toThrow('Нет данных')
})

test('другая сборка с таким же корневым элементом не проходит аудит', () => {
  const html = page('<meta name="description" content="Чужая страница">')
  expect(() => audit(html, () => 'Другое приложение')).toThrow('Нет данных')
})
