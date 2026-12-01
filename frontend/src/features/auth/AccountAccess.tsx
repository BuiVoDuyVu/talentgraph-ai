import { useRef, useState, type FormEvent } from 'react'
import { AlertBanner } from '../../components/ui/AlertBanner'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { TechnicalDetailsDrawer } from '../../components/ui/TechnicalDetailsDrawer'
import { ApiFailure, apiFetch } from '../../lib/api'
import { credentials, useAuth } from './AuthProvider'

export function AccountAccess() {
  const { signIn } = useAuth()
  const [register, setRegister] = useState(false)
  const [login, setLogin] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const lock = useRef(false)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const [fields, setFields] = useState<Record<string,string>>({})
  const [id, setId] = useState<string | null>(null)

  function switchMode() {
    setRegister(!register); setPassword(''); setFields({}); setError(''); setNotice(''); setId(null)
  }
  async function submit(event: FormEvent) {
    event.preventDefault()
    if (lock.current) return
    setNotice(''); setError(''); setId(null)
    const invalid: Record<string,string> = {}
    if (!/^[a-z0-9][a-z0-9._@-]{2,127}$/i.test(login.trim()) ||
        (login.includes('@') && !/^[^@]+@[^@]+\.invalid$/i.test(login.trim())))
      invalid.login = 'Use a synthetic handle or an address ending in .invalid.'
    const length = Array.from(password).length
    if (length < (register ? 12 : 1) || length > 256)
      invalid.password = register ? 'Use 12–256 characters.' : 'Enter a password of up to 256 characters.'
    setFields(invalid)
    if (Object.keys(invalid).length) { setError('Check the highlighted fields.'); return }
    lock.current = true
    setBusy(true)
    try {
      if (register) {
        await apiFetch('auth/registrations', credentials(login, password))
        setPassword(''); setRegister(false); setNotice('Candidate account created. Sign in to continue.')
      } else await signIn(login, password)
    } catch (failure) {
      setPassword('')
      const response = failure instanceof ApiFailure ? failure : null
      setId(response?.correlationId ?? null)
      const rejected = response?.detail?.fieldErrors ?? []
      setFields(Object.fromEntries(rejected.filter(e => ['login','password'].includes(e.field))
        .map(e => [e.field, 'Check this value and try again.'])))
      setError(response?.status === 401 ? 'Sign-in failed. Check your login and password.'
        : response?.status === 422 ? 'Check your account details and try again.'
        : response?.retryAfter ? 'Try again in ' + response.retryAfter + ' seconds.' : 'Account access is unavailable. Try again.')
    } finally { lock.current = false; setBusy(false) }
  }

  return <div className="grid max-w-lg gap-4">
    <h1>Account access</h1>
    <AlertBanner tone="warning">Synthetic data only. Use a demo login and a password created for this workspace.</AlertBanner>
    <Card><form onSubmit={submit} noValidate aria-busy={busy} className="grid gap-4">
      <h2>{register ? 'Candidate registration' : 'Sign in'}</h2>
      {notice && <AlertBanner tone="success">{notice}</AlertBanner>}
      {error && <AlertBanner tone="error">{error}</AlertBanner>}
      <label htmlFor="login">Synthetic login</label>
      <input id="login" className="rounded-r-sm border border-border-strong p-3" autoComplete="username" required
        value={login} onChange={e => setLogin(e.target.value)} aria-invalid={!!fields.login}
        aria-describedby={fields.login ? 'login-error' : undefined} />
      {fields.login && <span id="login-error" className="text-error-text">{fields.login}</span>}
      <label htmlFor="password">Password</label>
      <input id="password" className="rounded-r-sm border border-border-strong p-3" type="password" required
        autoComplete={register ? 'new-password' : 'current-password'} value={password} onChange={e => setPassword(e.target.value)}
        aria-invalid={!!fields.password} aria-describedby={fields.password ? 'password-error' : register ? 'password-help' : undefined} />
      {fields.password ? <span id="password-error" className="text-error-text">{fields.password}</span>
        : register && <span id="password-help">Use 12–256 characters. Spaces count.</span>}
      <Button type="submit" loading={busy}>{register ? 'Register candidate' : 'Sign in'}</Button>
      <Button variant="ghost" disabled={busy} onClick={switchMode}>{register ? 'Back to sign in' : 'Create candidate account'}</Button>
      {id && <TechnicalDetailsDrawer correlationId={id} />}
    </form></Card>
  </div>
}
