import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { AuthProvider } from '../auth/AuthProvider'
import { WorkspaceRoutes } from '../../routes/WorkspaceRoutes'

afterEach(() => { vi.unstubAllGlobals() })

const recruiterGrant = {
  actor: { accountId: '11111111-1111-4111-8111-111111111111', role: 'RECRUITER' as const },
  accessToken: 'synthetic-rec-token',
  expiresAt: new Date(Date.now() + 900_000).toISOString(),
}

it('transitions stages reusing commandId on 503, isolates button spinner, shows frozen apps, and reverts failed stage filter', async () => {
  const companyId = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb'
  const jobId = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'
  const appLiveId = 'dddddddd-dddd-4ddd-8ddd-ddddddddddd1'
  const appFrozenId = 'dddddddd-dddd-4ddd-8ddd-ddddddddddd2'
  let stageAttempt = 0
  let currentStage: 'SUBMITTED' | 'IN_REVIEW' = 'SUBMITTED'
  let currentRev = 1
  let resolveSlowStage!: (res: Response) => void

  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === '/api/v1/auth/sessions/refresh') return Response.json(recruiterGrant)
    if (url.startsWith('/api/v1/me/companies')) {
      return Response.json({
        items: [{ companyId, name: 'Pipeline Labs', description: 'Synthetic', revision: 0 }],
        page: { limit: 20, hasMore: false, nextCursor: null },
      })
    }
    if (url.startsWith(`/api/v1/companies/${companyId}/jobs`)) {
      return Response.json({
        items: [{
          jobId, companyId, title: 'Java Intern', description: 'D', requirementsText: 'R', requirements: [],
          location: 'HCMC', employmentType: 'INTERN', experienceBand: 'ENTRY', state: 'PUBLISHED',
          rowRevision: 2, contentRevision: 1, clearedContentRevision: 1, publishedAt: '2026-12-01T15:00:00Z', closedAt: null,
        }],
        page: { limit: 20, hasMore: false, nextCursor: null },
      })
    }
    if (url === `/api/v1/companies/${companyId}/dashboard`) {
      return Response.json({
        submitted: currentStage === 'SUBMITTED' ? 2 : 1,
        inReview: currentStage === 'IN_REVIEW' ? 1 : 0,
        offered: 0,
        rejected: 0,
      })
    }
    if (url.includes('stage=OFFERED')) {
      return Response.json({
        status: 503, errorCode: 'TEMPORARILY_UNAVAILABLE', message: 'Busy',
        correlationId: 'cid-pipe-fail', timestamp: '2026-12-02T00:00:00Z', path: url, retryable: true,
      }, { status: 503, headers: { 'X-Correlation-Id': 'cid-pipe-fail' } })
    }
    if (url.startsWith(`/api/v1/companies/${companyId}/applications`) && (!init?.method || init.method === 'GET')) {
      return Response.json({
        items: [
          {
            applicationId: appLiveId, jobId, stage: currentStage, revision: currentRev,
            submittedAt: '2026-12-02T01:00:00Z', subjectRevoked: false,
            history: [{ revision: 1, priorStage: null, stage: 'SUBMITTED', actorKind: 'CANDIDATE', occurredAt: '2026-12-02T01:00:00Z' }],
          },
          {
            applicationId: appFrozenId, jobId, stage: 'SUBMITTED', revision: 1,
            submittedAt: '2026-12-02T00:30:00Z', subjectRevoked: true,
            history: [{ revision: 1, priorStage: null, stage: 'SUBMITTED', actorKind: 'CANDIDATE', occurredAt: '2026-12-02T00:30:00Z' }],
          },
        ],
        page: { limit: 20, hasMore: false, nextCursor: null },
      })
    }
    if (url === `/api/v1/companies/${companyId}/applications/${appLiveId}/stages` && init?.method === 'POST') {
      stageAttempt++
      if (stageAttempt === 1) {
        return new Promise<Response>(resolve => { resolveSlowStage = resolve })
      }
      currentStage = 'IN_REVIEW'
      currentRev = 2
      return Response.json({
        revision: 2, priorStage: 'SUBMITTED', stage: 'IN_REVIEW', actorKind: 'RECRUITER', occurredAt: '2026-12-02T01:05:00Z',
      }, { status: 201 })
    }
    if (url.startsWith(`/api/v1/companies/${companyId}/shortlist`)) {
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    }
    throw new Error('Unexpected fetch: ' + url + ' ' + init?.method)
  })
  vi.stubGlobal('fetch', fetcher)

  render(<MemoryRouter initialEntries={['/recruiter']}><AuthProvider><WorkspaceRoutes /></AuthProvider></MemoryRouter>)
  const user = userEvent.setup()

  expect(await screen.findByText(/Application history is frozen/i)).toBeVisible()
  expect(screen.queryByRole('button', { name: `Begin review application ${appFrozenId}` })).toBeNull()

  // While Begin review is in flight, ONLY Begin review has aria-busy="true"; sibling Reject is disabled with aria-busy="false" (M-3)!
  const beginBtn = await screen.findByRole('button', { name: `Begin review application ${appLiveId}` })
  const rejectBtn = screen.getByRole('button', { name: `Reject application ${appLiveId}` })
  await user.click(beginBtn)
  await waitFor(() => expect(beginBtn).toHaveAttribute('aria-busy', 'true'))
  expect(rejectBtn).toBeDisabled()
  expect(rejectBtn).toHaveAttribute('aria-busy', 'false')

  resolveSlowStage(Response.json({
    status: 503, errorCode: 'TEMPORARILY_UNAVAILABLE', message: 'Busy',
    correlationId: 'cid-stage-retry', timestamp: '2026-12-02T00:00:00Z', path: 'stages', retryable: true,
  }, { status: 503 }))
  expect(await screen.findByText(/Could not update application stage/i)).toBeVisible()

  // Retry succeeds with 201 reusing EXACT SAME commandId!
  await user.click(screen.getByRole('button', { name: `Begin review application ${appLiveId}` }))
  expect(await screen.findByText(/Application moved to IN_REVIEW/i)).toBeVisible()

  const stageCalls = fetcher.mock.calls.filter(([u, init]) => u === `/api/v1/companies/${companyId}/applications/${appLiveId}/stages` && init?.method === 'POST')
  expect(stageCalls).toHaveLength(2)
  const body1 = JSON.parse(String(stageCalls[0]?.[1]?.body))
  const body2 = JSON.parse(String(stageCalls[1]?.[1]?.body))
  expect(body1.commandId).toBeTruthy()
  expect(body2.commandId).toBe(body1.commandId)

  // Stage filter failure reverts dropdown and forwards correlationId.
  const stageSelect = screen.getByLabelText('Stage') as HTMLSelectElement
  await user.selectOptions(stageSelect, 'OFFERED')
  expect(await screen.findByText(/Could not load company applications/i)).toBeVisible()
  expect(stageSelect.value).toBe('')
  expect(screen.getByText('cid-pipe-fail')).toBeInTheDocument()
})

it('invalidates commandId on non-retryable 409 INTENT_CONFLICT/REVISION_CONFLICT and clears stale inspected card on shortlist 404', async () => {
  const companyId = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb'
  const jobId = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'
  const appId = 'dddddddd-dddd-4ddd-8ddd-ddddddddddd9'
  const eligId = '44444444-4444-4444-8444-444444444441'
  const skillId = 'cccccccc-cccc-4ccc-8ccc-cccccccccccc'
  let stageAttempt = 0
  let shortlisted = false
  let failAdd404 = true

  const projection = {
    profileId: eligId,
    headline: 'Verified Synthetic Engineer',
    location: 'Ho Chi Minh City',
    experienceBand: 'ENTRY',
    skills: [{ canonicalSkillId: skillId, taxonomyVersion: 'v1', value: 'Java 21' }],
  }

  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === '/api/v1/auth/sessions/refresh') return Response.json(recruiterGrant)
    if (url.startsWith('/api/v1/me/companies')) {
      return Response.json({
        items: [{ companyId, name: 'Conflict Labs', description: 'Synthetic', revision: 0 }],
        page: { limit: 20, hasMore: false, nextCursor: null },
      })
    }
    if (url.startsWith(`/api/v1/companies/${companyId}/jobs`)) return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    if (url === `/api/v1/companies/${companyId}/dashboard`) return Response.json({ submitted: 1, inReview: 0, offered: 0, rejected: 0 })
    if (url.startsWith(`/api/v1/companies/${companyId}/applications`) && (!init?.method || init.method === 'GET')) {
      return Response.json({
        items: [{
          applicationId: appId, jobId, stage: 'SUBMITTED', revision: 1,
          submittedAt: '2026-12-02T01:00:00Z', subjectRevoked: false, history: [],
        }],
        page: { limit: 20, hasMore: false, nextCursor: null },
      })
    }
    if (url === `/api/v1/companies/${companyId}/applications/${appId}/stages` && init?.method === 'POST') {
      stageAttempt++
      if (stageAttempt === 1) {
        return Response.json({
          status: 409, errorCode: 'INTENT_CONFLICT', message: 'Conflict',
          correlationId: 'cid-intent', timestamp: '2026-12-02T00:00:00Z', path: url, retryable: false,
        }, { status: 409 })
      }
      return Response.json({
        revision: 2, priorStage: 'SUBMITTED', stage: 'IN_REVIEW', actorKind: 'RECRUITER', occurredAt: '2026-12-02T01:05:00Z',
      }, { status: 201 })
    }
    if (url.startsWith(`/api/v1/companies/${companyId}/shortlist?`) || url === `/api/v1/companies/${companyId}/shortlist`) {
      if (url.includes('cursor=bad-cur')) {
        return Response.json({
          status: 400, errorCode: 'INVALID_CURSOR', message: 'Invalid cursor',
          correlationId: 'cid-bad-cur', timestamp: '2026-12-02T00:00:00Z', path: url, retryable: false,
        }, { status: 400 })
      }
      return Response.json({
        items: shortlisted ? [projection] : [],
        page: { limit: 20, hasMore: shortlisted, nextCursor: shortlisted ? 'bad-cur' : null },
      })
    }
    if (url === `/api/v1/companies/${companyId}/profiles/${eligId}`) return Response.json(projection)
    if (url === `/api/v1/companies/${companyId}/shortlist/${eligId}` && init?.method === 'PUT') {
      if (failAdd404) {
        failAdd404 = false
        return new Response(null, { status: 404 })
      }
      shortlisted = true
      return new Response(null, { status: 204 })
    }
    if (url === `/api/v1/companies/${companyId}/shortlist/${eligId}` && init?.method === 'DELETE') {
      shortlisted = false
      return new Response(null, { status: 204 })
    }
    throw new Error('Unexpected fetch: ' + url + ' ' + init?.method)
  })
  vi.stubGlobal('fetch', fetcher)

  render(<MemoryRouter initialEntries={['/recruiter']}><AuthProvider><WorkspaceRoutes /></AuthProvider></MemoryRouter>)
  const user = userEvent.setup()

  // First stage move hits 409 INTENT_CONFLICT -> commandId MUST be invalidated so retry mints a NEW commandId (H-3)!
  await user.click(await screen.findByRole('button', { name: `Begin review application ${appId}` }))
  expect(await screen.findByText(/conflicted with an earlier recorded transition/i)).toBeVisible()
  await user.click(screen.getByRole('button', { name: `Begin review application ${appId}` }))
  expect(await screen.findByText(/Application moved to IN_REVIEW/i)).toBeVisible()
  const stageCalls = fetcher.mock.calls.filter(([u, init]) => u === `/api/v1/companies/${companyId}/applications/${appId}/stages` && init?.method === 'POST')
  expect(stageCalls).toHaveLength(2)
  const cmd1 = JSON.parse(String(stageCalls[0]?.[1]?.body)).commandId
  const cmd2 = JSON.parse(String(stageCalls[1]?.[1]?.body)).commandId
  expect(cmd1).toBeTruthy()
  expect(cmd2).toBeTruthy()
  expect(cmd2).not.toBe(cmd1)

  // Invalid UUID shows linked accessible field error (M-6).
  const input = screen.getByLabelText('Inspect eligible synthetic profile UUID')
  await user.type(input, 'not-a-uuid')
  await user.click(screen.getByRole('button', { name: 'Inspect profile' }))
  expect(await screen.findByText(/Enter a valid synthetic profile UUID/i)).toBeVisible()
  expect(input).toHaveAttribute('aria-invalid', 'true')
  expect(input).toHaveAttribute('aria-describedby', 'err-shortlist-profile-id')

  // Inspect eligible profile -> Add hits 404 (opted out!) -> clears stale inspected card (M-3)!
  await user.clear(input)
  await user.type(input, eligId)
  await user.click(screen.getByRole('button', { name: 'Inspect profile' }))
  expect(await screen.findByText('Verified Synthetic Engineer')).toBeVisible()
  await user.click(screen.getByRole('button', { name: 'Add to shortlist' }))
  expect(await screen.findByText(/not eligible for synthetic discovery and cannot be shortlisted/i)).toBeVisible()
  expect(screen.queryByRole('button', { name: 'Add to shortlist' })).toBeNull()

  // Inspect again -> Add succeeds -> Next shortlist page hits 400 INVALID_CURSOR -> recovers cleanly, then Remove works!
  await user.click(screen.getByRole('button', { name: 'Inspect profile' }))
  await user.click(await screen.findByRole('button', { name: 'Add to shortlist' }))
  expect(await screen.findByText(/added to manual shortlist/i)).toBeVisible()
  await user.click(await screen.findByRole('button', { name: 'Next shortlist page' }))
  expect(await screen.findByText(/page cursor is no longer valid/i)).toBeVisible()
  expect(screen.queryByRole('button', { name: 'Next shortlist page' })).toBeNull()

  const removeBtn = screen.getByRole('button', { name: `Remove shortlisted Verified Synthetic Engineer (${eligId.slice(0, 8)})` })
  await user.click(removeBtn)
  await waitFor(() => expect(screen.queryByRole('button', { name: `Remove shortlisted Verified Synthetic Engineer (${eligId.slice(0, 8)})` })).toBeNull())
})

it('resets in-flight appsLoading/inspecting and forwards Card aria-busy cleanly when switching companies (H-1, H-2, M-2)', async () => {
  const compA = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb1'
  const compB = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb2'
  const profA = '44444444-4444-4444-8444-444444444441'
  let resolveSlowFilterA!: (res: Response) => void
  let resolveSlowInspectA!: (res: Response) => void

  const fetcher = vi.fn(async (url: string) => {
    if (url === '/api/v1/auth/sessions/refresh') return Response.json(recruiterGrant)
    if (url.startsWith('/api/v1/me/companies')) {
      return Response.json({
        items: [
          { companyId: compA, name: 'Company Alpha', description: 'A', revision: 0 },
          { companyId: compB, name: 'Company Beta', description: 'B', revision: 0 },
        ],
        page: { limit: 20, hasMore: false, nextCursor: null },
      })
    }
    if (url.includes(`/companies/${compA}/applications`) && url.includes('stage=IN_REVIEW')) {
      return new Promise<Response>(resolve => { resolveSlowFilterA = resolve })
    }
    if (url === `/api/v1/companies/${compA}/profiles/${profA}`) {
      return new Promise<Response>(resolve => { resolveSlowInspectA = resolve })
    }
    if (url.includes('/jobs')) return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    if (url.includes('/dashboard')) return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 })
    if (url.includes('/applications')) return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    if (url.includes('/shortlist')) return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } })
    throw new Error('Unexpected fetch: ' + url)
  })
  vi.stubGlobal('fetch', fetcher)

  render(<MemoryRouter initialEntries={['/recruiter']}><AuthProvider><WorkspaceRoutes /></AuthProvider></MemoryRouter>)
  const user = userEvent.setup()

  // Trigger BOTH standalone appsLoading and inspecting on Company Alpha, verify <section aria-busy="true"> (M-2)!
  const stageSelect = await screen.findByLabelText('Stage')
  await user.selectOptions(stageSelect, 'IN_REVIEW')
  const pipelineCard = stageSelect.closest('section')
  await waitFor(() => expect(pipelineCard).toHaveAttribute('aria-busy', 'true'))

  const inspectInput = screen.getByLabelText('Inspect eligible synthetic profile UUID')
  await user.type(inspectInput, profA)
  await user.click(screen.getByRole('button', { name: 'Inspect profile' }))
  const shortlistCard = inspectInput.closest('section')
  await waitFor(() => expect(shortlistCard).toHaveAttribute('aria-busy', 'true'))

  // Switch to Company Beta while Company Alpha's requests are still in flight!
  await user.click(screen.getByRole('button', { name: 'Company Beta' }))
  await waitFor(() => {
    expect(screen.getByLabelText('Stage')).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Inspect profile' })).toBeEnabled()
  })

  // Resolve stale Company Alpha promises afterward — Company Beta remains interactive and uncorrupted!
  resolveSlowFilterA(Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } }))
  resolveSlowInspectA(Response.json({ profileId: profA, headline: 'Stale Alpha Profile', location: null, experienceBand: null, skills: [] }))
  await waitFor(() => expect(screen.queryByText('Stale Alpha Profile')).toBeNull())
  expect(screen.getByRole('button', { name: 'Reload pipeline' })).toBeEnabled()
})
