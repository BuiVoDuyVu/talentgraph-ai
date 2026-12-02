import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { AuthProvider } from '../auth/AuthProvider'
import { WorkspaceRoutes } from '../../routes/WorkspaceRoutes'

afterEach(() => { vi.unstubAllGlobals() })

const makeGrant = (role: 'RECRUITER' | 'ADMIN') => ({
  actor: { accountId: '11111111-1111-4111-8111-111111111111', role },
  accessToken: 'synthetic-bearer-token',
  expiresAt: new Date(Date.now() + 900_000).toISOString(),
})

it('browses published public jobs with filters, retries 503, and opens job details', async () => {
  const jobId = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'
  const companyId = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb'
  const job = {
    jobId, companyId, title: 'Java 21 Search Intern', description: 'Build explainable matching services.',
    requirementsText: 'Java, SQL, REST', location: 'Ho Chi Minh City', employmentType: 'INTERN', experienceBand: 'ENTRY',
    publishedAt: '2026-12-01T15:00:00Z', contentRevision: 1,
    requirements: [{ canonicalSkillId: 'cccccccc-cccc-4ccc-8ccc-cccccccccccc', taxonomyVersion: 'v1', priority: 'REQUIRED', minimumLevel: 'BASIC' }],
  }
  let failOnce = true
  const fetcher = vi.fn(async (url: string) => {
    if (url.startsWith('/api/v1/jobs?')) {
      if (failOnce) {
        failOnce = false
        return Response.json({ status: 503, errorCode: 'SEARCH_UNAVAILABLE', message: 'Unavailable',
          correlationId: 'cid-503', timestamp: '2026-12-01T00:00:00Z', path: '/api/v1/jobs', retryable: true }, { status: 503 })
      }
      return Response.json({ items: [job], page: { limit: 20, hasMore: false, nextCursor: null } })
    }
    if (url === `/api/v1/jobs/${jobId}`) return Response.json(job)
    if (url === `/api/v1/companies/${companyId}`) return Response.json({ companyId, name: 'Synthetic Labs VN', description: 'Fictional engineering studio.' })
    throw new Error('Unexpected fetch: ' + url)
  })
  vi.stubGlobal('fetch', fetcher)

  render(<MemoryRouter initialEntries={['/']}><AuthProvider><WorkspaceRoutes /></AuthProvider></MemoryRouter>)
  const user = userEvent.setup()

  expect(await screen.findByText(/temporarily unavailable/i)).toBeVisible()
  await user.click(screen.getByRole('button', { name: 'Retry' }))

  expect(await screen.findByRole('link', { name: 'Java 21 Search Intern' })).toBeVisible()
  await user.type(screen.getByLabelText('Keyword'), 'Java')
  await user.click(screen.getByRole('button', { name: 'Search jobs' }))
  await waitFor(() => expect(fetcher.mock.calls.some(([u]) => String(u).includes('query=Java'))).toBe(true))

  await user.click(screen.getByRole('link', { name: 'Java 21 Search Intern' }))
  expect(await screen.findByText(/Synthetic Labs VN/i)).toBeVisible()
  expect(screen.getByText('cccccccc-cccc-4ccc-8ccc-cccccccccccc')).toBeVisible()
})

it('treats 400 invalid jobId and disabled-company 404 as unavailable on PublicJobDetail', async () => {
  const jobId = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'
  const companyId = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb'
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url === `/api/v1/jobs/${jobId}`) {
      return Response.json({
        jobId, companyId, title: 'Hidden Job', description: 'D', requirementsText: 'R', requirements: [],
        location: 'HCMC', employmentType: 'INTERN', experienceBand: 'ENTRY', publishedAt: '2026-12-01T00:00:00Z', contentRevision: 1,
      })
    }
    if (url === `/api/v1/companies/${companyId}`) return new Response(null, { status: 404 })
    return new Response(null, { status: 400 })
  }))
  render(<MemoryRouter initialEntries={[`/jobs/${jobId}`]}><AuthProvider><WorkspaceRoutes /></AuthProvider></MemoryRouter>)
  expect(await screen.findByText('Listing unavailable')).toBeVisible()
  expect(screen.queryByText('Hidden Job')).toBeNull()
})

it('creates and edits company, creates and edits job with structured requirements, handles 409 reload, and closes job', async () => {
  const companyId = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb'
  const jobId = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'
  const skillId = 'cccccccc-cccc-4ccc-8ccc-cccccccccccc'
  let createdJob = {
    jobId, companyId, title: 'Backend Intern', description: 'Java services', requirementsText: 'SQL',
    requirements: [{ canonicalSkillId: skillId, taxonomyVersion: 'v1', priority: 'REQUIRED', minimumLevel: 'BASIC' }],
    location: 'Ho Chi Minh City', employmentType: 'INTERN', experienceBand: 'ENTRY',
    state: 'DRAFT', rowRevision: 0, contentRevision: 1, clearedContentRevision: null, publishedAt: null, closedAt: null,
  }
  let putCount = 0
  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === '/api/v1/auth/sessions/refresh') return Response.json(makeGrant('RECRUITER'))
    if (url.startsWith('/api/v1/me/companies')) return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    if (url === '/api/v1/companies' && init?.method === 'POST') {
      return Response.json({ companyId, name: 'Synthetic Studio', description: 'Fictional team', revision: 0 }, { status: 201 })
    }
    if (url === `/api/v1/companies/${companyId}` && init?.method === 'PATCH') {
      return Response.json({ companyId, name: 'Synthetic Studio Saigon', description: 'Fictional team', revision: 1 })
    }
    if (url.startsWith(`/api/v1/companies/${companyId}/jobs`) && (!init?.method || init.method === 'GET')) {
      return Response.json({ items: [createdJob], page: { limit: 20, hasMore: false, nextCursor: null } })
    }
    if (url === `/api/v1/companies/${companyId}/jobs` && init?.method === 'POST') {
      return Response.json(createdJob, { status: 201 })
    }
    if (url === `/api/v1/companies/${companyId}/jobs/${jobId}` && init?.method === 'PUT') {
      putCount++
      if (putCount === 1) {
        return Response.json({ status: 409, errorCode: 'REVISION_CONFLICT', message: 'Conflict',
          correlationId: 'cid-409', timestamp: '2026-12-01T00:00:00Z', path: url, retryable: false }, { status: 409 })
      }
      createdJob = { ...createdJob, title: 'Backend Intern v2', rowRevision: 1, contentRevision: 2 }
      return Response.json(createdJob)
    }
    if (url === `/api/v1/companies/${companyId}/jobs/${jobId}/publish`) {
      return Response.json({ status: 409, errorCode: 'INVALID_STATE', message: 'Conflict',
        correlationId: 'cid-pub', timestamp: '2026-12-01T00:00:00Z', path: url, retryable: false }, { status: 409 })
    }
    if (url === `/api/v1/companies/${companyId}/jobs/${jobId}/close`) {
      return Response.json({ ...createdJob, state: 'CLOSED', rowRevision: 2, closedAt: '2026-12-01T15:05:00Z' })
    }
    if (url === `/api/v1/companies/${companyId}/dashboard`) {
      return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 })
    }
    if (url.startsWith(`/api/v1/companies/${companyId}/applications`)) {
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    }
    if (url.startsWith(`/api/v1/companies/${companyId}/shortlist`)) {
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    }
    throw new Error('Unexpected fetch: ' + url + ' ' + init?.method)
  })
  vi.stubGlobal('fetch', fetcher)

  render(<MemoryRouter initialEntries={['/recruiter']}><AuthProvider><WorkspaceRoutes /></AuthProvider></MemoryRouter>)
  const user = userEvent.setup()

  await user.type(await screen.findByLabelText('Company name'), 'Synthetic Studio')
  await user.type(screen.getByLabelText('Company description'), 'Fictional team')
  await user.click(screen.getByRole('button', { name: 'Create company' }))
  expect(await screen.findByText(/Fictional company created/i)).toBeVisible()

  // Edit company (PATCH)
  const editCompInput = screen.getByLabelText('Selected company name')
  await user.clear(editCompInput)
  await user.type(editCompInput, 'Synthetic Studio Saigon')
  await user.click(screen.getByRole('button', { name: 'Save company details' }))
  expect(await screen.findByText(/Company profile updated/i)).toBeVisible()

  // Create draft job with structured skill requirement + minimumLevel
  await user.type(screen.getByLabelText('Job title'), 'Backend Intern')
  await user.type(screen.getByLabelText('Job description'), 'Java services')
  await user.type(screen.getByLabelText('Requirements summary'), 'SQL')
  await user.click(screen.getByRole('button', { name: 'Add skill requirement' }))
  await user.type(screen.getByLabelText('Canonical skill UUID #1'), skillId)
  await user.type(screen.getByLabelText('Minimum level #1'), 'BASIC')
  await user.click(screen.getByRole('button', { name: 'Create draft job' }))
  expect(await screen.findByText(/Draft job created/i)).toBeVisible()

  // Edit job -> hit 409 REVISION_CONFLICT -> reload -> edit succeeds
  await user.click(screen.getByRole('button', { name: 'Edit Backend Intern' }))
  await user.click(screen.getByRole('button', { name: 'Save job changes' }))
  expect(await screen.findByText(/Job revision conflict/i)).toBeVisible()
  await user.click(screen.getAllByRole('button', { name: 'Reload jobs' })[0]!)
  await user.click(await screen.findByRole('button', { name: 'Edit Backend Intern' }))
  await user.click(screen.getByRole('button', { name: 'Save job changes' }))
  expect(await screen.findByText(/Job updated and returned to DRAFT/i)).toBeVisible()

  // Uncleared publish blocked, then close job succeeds
  await user.click(screen.getByRole('button', { name: 'Publish Backend Intern v2' }))
  expect(await screen.findByRole('alert')).toHaveTextContent(/admin content clearance/i)

  await user.click(screen.getByRole('button', { name: 'Close Backend Intern v2' }))
  expect(await screen.findByText(/Job closed permanently/i)).toBeVisible()
})

it('clears a draft job, paginates companies/jobs, and disables a company in Admin moderation workspace', async () => {
  const companyId = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb'
  const jobId = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'
  let cleared: number | null = null
  let enabled = true
  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === '/api/v1/auth/sessions/refresh') return Response.json(makeGrant('ADMIN'))
    if (url.startsWith('/api/v1/admin/moderation/accounts')) return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    if (url.startsWith('/api/v1/admin/moderation/companies')) {
      return Response.json({
        items: [{ companyId, name: 'Synthetic Studio', enabled, revision: enabled ? 0 : 1 }],
        page: { limit: 20, hasMore: !url.includes('cursor='), nextCursor: url.includes('cursor=') ? null : 'cur-comp-2' },
      })
    }
    if (url.startsWith('/api/v1/admin/moderation/jobs')) {
      return Response.json({
        items: [{
          jobId, companyId, title: 'Backend Intern', description: 'D', requirementsText: 'R', requirements: [],
          location: 'HCMC', employmentType: 'INTERN', experienceBand: 'ENTRY', state: 'DRAFT',
          rowRevision: cleared ? 1 : 0, contentRevision: 1, clearedContentRevision: cleared, publishedAt: null, closedAt: null,
        }],
        page: { limit: 20, hasMore: !url.includes('cursor='), nextCursor: url.includes('cursor=') ? null : 'cur-job-2' },
      })
    }
    if (url.startsWith('/api/v1/admin/audit-events')) return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    if (url === '/api/v1/admin/screening/summary') {
      return Response.json({
        countsByStatus: { PENDING_SCREENING: 0, VALID: 0, INVALID_FILE: 0, QUARANTINED: 0, DUPLICATE: 0, SUSPECTED_SPAM: 0, NEEDS_REVIEW: 0, PROCESSING_FAILED: 0 },
        pendingHumanReviewCount: 0, stage1BlockedOrReusedCount: 0, stage2EligibleCount: 0, medianProcessingDurationMs: null,
      })
    }
    if (url.startsWith('/api/v1/admin/screening/review-queue')) return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    if (url === `/api/v1/admin/jobs/${jobId}/clearance` && init?.method === 'POST') {
      cleared = 1
      return Response.json({ jobId, state: 'DRAFT', rowRevision: 1, contentRevision: 1, clearedContentRevision: 1, auditId: 'audit-clear-1' })
    }
    if (url === `/api/v1/admin/companies/${companyId}` && init?.method === 'PATCH') {
      enabled = false
      return Response.json({ companyId, name: 'Synthetic Studio', enabled: false, revision: 1, auditId: 'audit-comp-1' })
    }
    throw new Error('Unexpected fetch: ' + url)
  })
  vi.stubGlobal('fetch', fetcher)

  render(<MemoryRouter initialEntries={['/admin']}><AuthProvider><WorkspaceRoutes /></AuthProvider></MemoryRouter>)
  const user = userEvent.setup()

  await user.click(await screen.findByRole('button', { name: 'Clear job Backend Intern' }))
  expect(await screen.findByText(/Job content revision cleared and audited/i)).toBeVisible()

  await user.click(screen.getByRole('button', { name: 'Disable company Synthetic Studio' }))
  expect(await screen.findByText(/Company updated \(disabled\) and audited/i)).toBeVisible()

  await user.click(screen.getByRole('button', { name: 'Next companies page' }))
  await waitFor(() => expect(fetcher.mock.calls.some(([u]) => String(u).includes('cursor=cur-comp-2'))).toBe(true))

  await user.click(screen.getByRole('button', { name: 'Next jobs page' }))
  await waitFor(() => expect(fetcher.mock.calls.some(([u]) => String(u).includes('cursor=cur-job-2'))).toBe(true))
})
