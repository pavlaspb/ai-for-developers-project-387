import { expect, test } from 'vitest'
import { audit } from './audit.mjs'

function page(head) {
  return `<head>${head}</head><body><div id="root"></div><script type="module" src="/app.js"></script></body>`
}

test('описание проверяется в исходном head до выполнения скриптов', () => {
  expect(audit(page('')).result).toBe('missing')
  expect(audit(page('<meta name="description" content="  ">')).result).toBe('missing')
  expect(audit(page('<meta content="Запись" name="Description">')).result).toBe('ok')
})

test('страница ошибки не подтверждает наличие или отсутствие описания', () => {
  expect(() => audit('<h1>Ошибка</h1>')).toThrow('Нет данных')
})
