import { readFileSync } from 'node:fs'
import { JSDOM } from 'jsdom'

function readBundle(src) {
  return readFileSync(new URL(`./dist${src}`, import.meta.url), 'utf8')
}

export function audit(html, loadBundle = readBundle) {
  const { document } = new JSDOM(html).window
  const src = document.querySelector('script[type="module"][src]')?.getAttribute('src')
  if (!document.querySelector('#root') || !/^\/assets\/index-[\w-]+\.js$/.test(src)
    || !loadBundle(src).includes('Календарь звонков')) {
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
