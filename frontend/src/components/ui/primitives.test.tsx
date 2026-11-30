import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, it, vi } from 'vitest'
import { Button } from './Button'
import { StatusBadge } from './StatusBadge'
import { AlertBanner } from './AlertBanner'
import { TechnicalDetailsDrawer } from './TechnicalDetailsDrawer'
import { SkeletonCard } from './Card'
import { ProvenanceChip } from './ProvenanceChip'

it.each([
  ['SUPPORTED', 'Supported'], ['CONFIRMED_MISSING', 'Confirmed missing'], ['UNKNOWN', 'Unknown'],
  ['SUBMITTED', 'Submitted'], ['IN_REVIEW', 'In review'], ['OFFERED', 'Offered'], ['REJECTED', 'Rejected'],
  ['KEYWORD_FALLBACK', 'Keyword fallback'],
] as const)('renders %s with a readable label and decorative icon', (status, label) => {
  render(<StatusBadge status={status} />)
  expect(screen.getByText(label).querySelector('svg')).toHaveAttribute('aria-hidden','true')
})

it('blocks duplicate submissions while busy, then allows submission', async () => {
  const submit = vi.fn((e: React.FormEvent) => e.preventDefault())
  const form = (loading: boolean) => <form onSubmit={submit}><Button type="submit" loading={loading}>Save</Button></form>
  const user = userEvent.setup()
  const view = render(form(true))
  const save = screen.getByRole('button', { name: 'Save' })
  expect(save).toHaveAttribute('aria-busy', 'true')
  expect(save).toBeDisabled()
  await user.dblClick(save)
  expect(submit).not.toHaveBeenCalled()
  view.rerender(form(false))
  await user.click(save)
  expect(submit).toHaveBeenCalledOnce()
})
it('announces errors immediately and routine status politely', () => {
  const view = render(<AlertBanner tone="error">Try again</AlertBanner>)
  expect(screen.getByRole('alert')).toHaveTextContent('Try again')
  view.rerender(<AlertBanner tone="success">Saved</AlertBanner>)
  expect(screen.getByRole('status')).toHaveAttribute('aria-live','polite')
})
it('discloses and collapses technical metadata', async () => {
  const user = userEvent.setup()
  render(<TechnicalDetailsDrawer correlationId="request-id" ETag="revision-id" operationKey="operation-id" microUsd="0" />)
  const summary = screen.getByText('Technical details')
  expect(summary.parentElement).not.toHaveAttribute('open')
  await user.click(summary)
  expect(summary.parentElement).toHaveAttribute('open')
  expect(screen.getByText('request-id')).toBeVisible()
  await user.click(summary)
  expect(summary.parentElement).not.toHaveAttribute('open')
})
it('distinguishes both provenance sources and marks loading content busy', () => {
  render(<><ProvenanceChip source="EXTRACTION_ACCEPTED" /><ProvenanceChip source="OWNER_AUTHORED" /><SkeletonCard /></>)
  expect(screen.getByText('Accepted extraction')).toBeVisible()
  expect(screen.getByText('Owner authored')).toBeVisible()
  expect(screen.getByLabelText('Loading content')).toHaveAttribute('aria-busy','true')
})
