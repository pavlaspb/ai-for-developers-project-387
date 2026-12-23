import { readFileSync } from 'node:fs'
import { JSDOM } from 'jsdom'

export function audit(html) {
  const { document } = new JSDOM(html).window
  if (!document.querySelector('#root') || !document.querySelector('script[type="module"][src]')) {
    throw new Error('Нет данных для аудита — не найдена точка входа календаря')
  }

  const descriptions = [...document.head.querySelectorAll('meta[name="description" i]')]
  return {
    page: '/',
    check: 'meta-description',
    tags: descriptions.length,
    result: descriptions.some(tag => tag.content.trim()) ? 'ok' : 'missing',
  }
}

if (import.meta.main) {
  const html = readFileSync(new URL('./dist/index.html', import.meta.url), 'utf8')
  console.log(JSON.stringify(audit(html), null, 2))
}
