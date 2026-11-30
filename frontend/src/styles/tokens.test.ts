import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { expect, it } from 'vitest'

const stylesheet = readFileSync(resolve('src/styles/tokens.css'), 'utf8')

it('preserves all 35 approved declarations and values', () => {
  const specification = readFileSync(resolve('../docs/design/UI-UX-SPEC.md'), 'utf8')
  const expected = [...specification.matchAll(/\x60(--tg-[\w-]+): ([^\x60]+)\x60 \|/g)].map(m => m.slice(1, 3))
  const actual = [...stylesheet.matchAll(/(--tg-[\w-]+):\s*([^;]+);/g)].map(m => m.slice(1, 3))
  expect(expected).toHaveLength(35)
  expect(actual.sort()).toEqual(expected.sort())
})
