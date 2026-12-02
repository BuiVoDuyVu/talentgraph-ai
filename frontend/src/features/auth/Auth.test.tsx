import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router-dom'
import { expect, it, vi } from 'vitest'
import { createSessionCoordinator } from './session'
import { connectSession } from './sessionClient'
import { AuthProvider, useAuth } from './AuthProvider'
import { WorkspaceRoutes } from '../../routes/WorkspaceRoutes'

function Controls() {
  const { actor, refreshSession, signOut } = useAuth()
  const { pathname } = useLocation()
  return <><output>{pathname}</output>
    <button onClick={() => void Promise.all([refreshSession(),refreshSession()]).catch(() => {})}>Refresh</button>
    {actor && <button onClick={() => void signOut()}>Sign out</button>}
  </>
}
const grant = (role = 'CANDIDATE') => ({ actor: { accountId: 'fixture', role }, accessToken: crypto.randomUUID(),
  expiresAt: new Date(Date.now()+900000).toISOString() })
function open(path='/auth') {
  render(<MemoryRouter initialEntries={[path]}><AuthProvider><WorkspaceRoutes /><Controls /></AuthProvider></MemoryRouter>)
  return userEvent.setup()
}
it('registers a candidate, preserves password spaces, uses the server role and revokes on sign out', async () => {
  const session = grant('RECRUITER')
  const authQueue = [
    Response.json(session.actor, { status: 201 }),
    Response.json(session),
    new Response(null,{status:204}),
  ]
  const fetcher = vi.fn().mockImplementation((url: string) => {
    if (String(url).startsWith('/api/v1/me/companies')) {
      return Promise.resolve(Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } }))
    }
    return Promise.resolve(authQueue.shift() ?? new Response(null, { status: 500 }))
  })
  vi.stubGlobal('fetch',fetcher)
  const user = open()
  await user.click(screen.getByRole('button',{name:'Create candidate account'}))
  const secret = ' ' + crypto.randomUUID() + ' '
  await user.type(screen.getByLabelText('Synthetic login'),'demo-candidate')
  await user.type(screen.getByLabelText('Password'),secret)
  await user.click(screen.getByRole('button',{name:'Register candidate'}))
  expect(await screen.findByText(/account created/i)).toBeVisible()
  const authCalls = () => fetcher.mock.calls.filter(([u]) => String(u).startsWith('/api/v1/auth/'))
  expect(JSON.parse(authCalls()[0]![1].body)).toEqual({login:'demo-candidate',password:secret})
  await user.type(screen.getByLabelText('Password'),secret)
  await user.click(screen.getByRole('button',{name:'Sign in'}))
  expect(await screen.findByText('/recruiter')).toBeVisible()
  expect(window.localStorage.length + window.sessionStorage.length).toBe(0)
  await user.click(screen.getByRole('button',{name:'Sign out'}))
  expect(await screen.findByText('/auth')).toBeVisible()
  expect(authCalls()[2]![1].headers.get('Authorization')).toBe('Bearer '+session.accessToken)
})
it('links local and server field errors to the form', async () => {
  vi.stubGlobal('fetch',vi.fn().mockResolvedValue(Response.json({status:422,errorCode:'INVALID_VALUE',
    message:'Invalid value',correlationId:'fixture',path:'/auth/registrations',timestamp:'2026-12-01',retryable:false,
    fieldErrors:[{field:'login',code:'INVALID_VALUE'}]}, {status:422})))
  const user = open()
  await user.click(screen.getByRole('button',{name:'Create candidate account'}))
  await user.click(screen.getByRole('button',{name:'Register candidate'}))
  expect(screen.getByLabelText('Password')).toHaveAccessibleDescription('Use 12–256 characters.')
  await user.type(screen.getByLabelText('Synthetic login'),'fixture-login')
  await user.type(screen.getByLabelText('Password'),crypto.randomUUID())
  await user.click(screen.getByRole('button',{name:'Register candidate'}))
  await waitFor(() => expect(screen.getByLabelText('Synthetic login')).toHaveAccessibleDescription('Check this value and try again.'))
  expect(screen.getByRole('alert')).toBeVisible()
})
it('coalesces refresh with no body or media type and redirects on expiration', async () => {
  const fetcher = vi.fn().mockImplementation((url: string) => {
    if (String(url).startsWith('/api/v1/jobs')) {
      return Promise.resolve(Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } }))
    }
    return Promise.resolve(new Response(null,{status:401}))
  })
  vi.stubGlobal('fetch',fetcher)
  const user = open('/')
  await user.click(screen.getByRole('button',{name:'Refresh'}))
  expect(await screen.findByText('/auth')).toBeVisible()
  const authCalls = fetcher.mock.calls.filter(([u]) => String(u).startsWith('/api/v1/auth/'))
  expect(authCalls).toHaveLength(1)
  const [url,options] = authCalls[0]!
  expect(url).toBe('/api/v1/auth/sessions/refresh')
  expect(options.credentials).toBe('include')
  expect(options.body).toBeUndefined()
  expect(options.headers.has('Content-Type')).toBe(false)
})
it('withholds the admin workspace from a restored candidate session', async () => {
  vi.stubGlobal('fetch',vi.fn().mockResolvedValue(Response.json(grant())))
  open('/admin')
  expect(await screen.findByText('Access restricted')).toBeVisible()
  expect(screen.queryByText('In development')).toBeNull()
})

it('revokes the live refresh session when the access token expires before sign out', async () => {
  const original = grant(), renewed = grant()
  const authQueue = [
    Response.json(original),
    new Response(null,{status:401}),
    Response.json(renewed),
    new Response(null,{status:204}),
  ]
  const fetcher = vi.fn().mockImplementation((url: string) => {
    if (url === '/api/v1/profile') {
      return Promise.resolve(Response.json({status:409,errorCode:'INVALID_STATE',message:'No profile',
        correlationId:'fixture',path:'/api/v1/profile',timestamp:'2026-12-01',retryable:false},{status:409}))
    }
    if (url.startsWith('/api/v1/cleanups') || url.startsWith('/api/v1/resumes')) {
      return Promise.resolve(Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } }))
    }
    return Promise.resolve(authQueue.shift() ?? new Response(null,{status:500}))
  })
  vi.stubGlobal('fetch',fetcher)
  const user = open('/candidate')
  await user.click(await screen.findByRole('button',{name:'Sign out'}))
  expect(await screen.findByText('/auth')).toBeVisible()
  const authCalls = fetcher.mock.calls.filter(call => String(call[0]).startsWith('/api/v1/auth/'))
  expect(authCalls.map(call => call[0])).toEqual([
    '/api/v1/auth/sessions/refresh','/api/v1/auth/sessions/current',
    '/api/v1/auth/sessions/refresh','/api/v1/auth/sessions/current',
  ])
  expect(authCalls[3]![1].headers.get('Authorization')).toBe('Bearer '+renewed.accessToken)
})

it('shares one worker coordinator rotation between two clients', async () => {
  const rotated = grant()
  const fetcher = vi.fn().mockResolvedValue(Response.json(rotated))
  vi.stubGlobal('fetch', fetcher)
  const coordinator = createSessionCoordinator(vi.fn())
  const refresh = () => coordinator({ kind: 'refresh', token: 'previous' })
  expect(await Promise.all([refresh(), refresh()])).toEqual([rotated, rotated])
  expect(fetcher.mock.calls.map(([url]) => url)).toEqual(['/api/v1/auth/sessions/refresh'])
})

it('adopts a peer snapshot under the lock even when the update broadcast is delayed', async () => {
  const channels = new Set<TestChannel>()
  class TestChannel {
    onmessage?: (event: { data: { kind: string } }) => void
    constructor() { channels.add(this) }
    postMessage(data: { kind: string }) {
      // Withhold unsolicited updates throughout the race. Only query/reply messages arrive.
      if (data.kind === 'update') return
      for (const other of channels) {
        if (other !== this) queueMicrotask(() => other.onmessage?.({ data }))
      }
    }
    close() { channels.delete(this) }
  }
  const held = new Set<string>()
  const tails = new Map<string, Promise<void>>()
  const locks = {
    query: async () => ({ held: [...held].map(name => ({ name })) }),
    request<T>(name: string, action: () => Promise<T>) {
      const result = (tails.get(name) ?? Promise.resolve()).then(async () => {
        held.add(name)
        try { return await action() } finally { held.delete(name) }
      })
      tails.set(name, result.then(() => {}, () => {}))
      return result
    },
  }
  const rotated = grant()
  const fetcher = vi.fn().mockResolvedValue(Response.json(rotated))
  vi.stubGlobal('fetch', fetcher)
  vi.stubGlobal('SharedWorker', undefined)
  vi.stubGlobal('BroadcastChannel', TestChannel)
  vi.stubGlobal('navigator', Object.create(navigator, { locks: { value: locks } }))
  const first = connectSession(vi.fn()), second = connectSession(vi.fn())
  try {
    const command = { kind: 'refresh', token: 'previous' } as const
    expect(await Promise.all([first.execute(command), second.execute(command)])).toEqual([rotated, rotated])
    expect(fetcher.mock.calls.map(([url]) => url)).toEqual(['/api/v1/auth/sessions/refresh'])
  } finally {
    first.close()
    second.close()
    vi.unstubAllGlobals()
  }
})
