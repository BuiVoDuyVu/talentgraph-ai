import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router-dom'
import { expect, it, vi } from 'vitest'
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
  const fetcher = vi.fn().mockResolvedValueOnce(Response.json(session.actor, { status: 201 }))
    .mockResolvedValueOnce(Response.json(session)).mockResolvedValueOnce(new Response(null,{status:204}))
  vi.stubGlobal('fetch',fetcher)
  const user = open()
  await user.click(screen.getByRole('button',{name:'Create candidate account'}))
  const secret = ' ' + crypto.randomUUID() + ' '
  await user.type(screen.getByLabelText('Synthetic login'),'demo-candidate')
  await user.type(screen.getByLabelText('Password'),secret)
  await user.click(screen.getByRole('button',{name:'Register candidate'}))
  expect(await screen.findByText(/account created/i)).toBeVisible()
  expect(JSON.parse(fetcher.mock.calls[0]![1].body)).toEqual({login:'demo-candidate',password:secret})
  await user.type(screen.getByLabelText('Password'),secret)
  await user.click(screen.getByRole('button',{name:'Sign in'}))
  expect(await screen.findByText('/recruiter')).toBeVisible()
  expect(window.localStorage.length + window.sessionStorage.length).toBe(0)
  await user.click(screen.getByRole('button',{name:'Sign out'}))
  expect(await screen.findByText('/auth')).toBeVisible()
  expect(fetcher.mock.calls[2]![1].headers.get('Authorization')).toBe('Bearer '+session.accessToken)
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
  const fetcher = vi.fn().mockResolvedValue(new Response(null,{status:401}))
  vi.stubGlobal('fetch',fetcher)
  const user = open('/')
  await user.click(screen.getByRole('button',{name:'Refresh'}))
  expect(await screen.findByText('/auth')).toBeVisible()
  expect(fetcher).toHaveBeenCalledTimes(1)
  const [url,options] = fetcher.mock.calls[0]!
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
  const fetcher = vi.fn().mockResolvedValueOnce(Response.json(original))
    .mockResolvedValueOnce(new Response(null,{status:401}))
    .mockResolvedValueOnce(Response.json(renewed))
    .mockResolvedValueOnce(new Response(null,{status:204}))
  vi.stubGlobal('fetch',fetcher)
  const user = open('/candidate')
  await user.click(await screen.findByRole('button',{name:'Sign out'}))
  expect(await screen.findByText('/auth')).toBeVisible()
  expect(fetcher.mock.calls.map(call => call[0])).toEqual([
    '/api/v1/auth/sessions/refresh','/api/v1/auth/sessions/current',
    '/api/v1/auth/sessions/refresh','/api/v1/auth/sessions/current',
  ])
  expect(fetcher.mock.calls[3]![1].headers.get('Authorization')).toBe('Bearer '+renewed.accessToken)
})
