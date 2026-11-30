import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, it, vi } from 'vitest'
import { HealthStatusWidget } from './HealthStatusWidget'

it('transitions from loading to backend-confirmed UP', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({ status: 'UP' })))
  render(<HealthStatusWidget />)
  expect(screen.getByRole('status')).toHaveTextContent('Loading')
  expect(await screen.findByText('Healthy (UP)')).toBeVisible()
})
it.each([503, 0])('recovers from failure %s on explicit retry', async status => {
  const fetcher = vi.fn()
  if (status) fetcher.mockResolvedValueOnce(new Response(null, { status }))
  else fetcher.mockRejectedValueOnce(new TypeError())
  fetcher.mockResolvedValueOnce(Response.json({ status: 'UP' }))
  vi.stubGlobal('fetch', fetcher)
  render(<HealthStatusWidget />)
  expect(screen.getByRole('status')).toHaveTextContent('Loading')
  expect(await screen.findByText(/Unavailable/)).toBeVisible()
  await userEvent.setup().click(screen.getByRole('button', { name: 'Retry' }))
  expect(await screen.findByText('Healthy (UP)')).toBeVisible()
  expect(fetcher).toHaveBeenCalledTimes(2)
})
