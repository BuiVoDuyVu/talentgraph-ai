import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { AlertBanner } from '../../components/ui/AlertBanner'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { StatusBadge } from '../../components/ui/StatusBadge'
import { TechnicalDetailsDrawer } from '../../components/ui/TechnicalDetailsDrawer'
import {
  ApiFailure,
  type AccountControlView,
  type AccountResultView,
  type AuditEventView,
  type Page,
  type ReasonCode,
} from '../../lib/api'
import { useAuth } from '../auth/AuthProvider'

type AuditFilterState = {
  action: string
  targetToken: string
  from: string
  to: string
}

const EMPTY_FILTERS: AuditFilterState = { action: '', targetToken: '', from: '', to: '' }

export function AdminModerationWorkspace() {
  const { authedFetch } = useAuth()
  const [accounts, setAccounts] = useState<AccountControlView[]>([])
  const [accountCursor, setAccountCursor] = useState<string | null>(null)
  const [accountHasPriorPage, setAccountHasPriorPage] = useState(false)
  const [accountsLoading, setAccountsLoading] = useState(true)
  const [accountsError, setAccountsError] = useState('')

  const [audits, setAudits] = useState<AuditEventView[]>([])
  const [auditCursor, setAuditCursor] = useState<string | null>(null)
  const [auditHasPriorPage, setAuditHasPriorPage] = useState(false)
  const [auditsLoading, setAuditsLoading] = useState(true)
  const [auditsError, setAuditsError] = useState('')
  const [filters, setFilters] = useState<AuditFilterState>(EMPTY_FILTERS)
  const [appliedFilters, setAppliedFilters] = useState<AuditFilterState>(EMPTY_FILTERS)

  const [disableReason, setDisableReason] = useState<ReasonCode>('POLICY_VIOLATION')
  const [busyId, setBusyId] = useState<string | null>(null)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const [lastAuditId, setLastAuditId] = useState<string | null>(null)
  const [correlationId, setCorrelationId] = useState<string | null>(null)

  const loadAccounts = useCallback(async (cursor?: string) => {
    setAccountsLoading(true); setAccountsError('')
    try {
      const qs = new URLSearchParams({ limit: '20' })
      if (cursor) qs.set('cursor', cursor)
      const acctPage = await authedFetch<Page<AccountControlView>>(`admin/moderation/accounts?${qs.toString()}`)
      setAccounts(Array.isArray(acctPage?.items) ? acctPage.items : [])
      setAccountCursor(acctPage?.page?.nextCursor ?? null)
      setAccountHasPriorPage(Boolean(cursor))
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null
      setCorrelationId(res?.correlationId ?? null)
      setAccountsError('Could not load account controls.')
    } finally { setAccountsLoading(false) }
  }, [authedFetch])

  const loadAudits = useCallback(async (activeFilters: AuditFilterState, cursor?: string) => {
    setAuditsLoading(true); setAuditsError('')
    try {
      const qs = new URLSearchParams({ limit: '20' })
      if (activeFilters.action.trim()) qs.set('action', activeFilters.action.trim())
      if (activeFilters.targetToken.trim()) qs.set('targetToken', activeFilters.targetToken.trim())
      if (activeFilters.from.trim()) qs.set('from', activeFilters.from.trim())
      if (activeFilters.to.trim()) qs.set('to', activeFilters.to.trim())
      if (cursor) qs.set('cursor', cursor)
      const auditPage = await authedFetch<Page<AuditEventView>>(`admin/audit-events?${qs.toString()}`)
      setAudits(Array.isArray(auditPage?.items) ? auditPage.items : [])
      setAuditCursor(auditPage?.page?.nextCursor ?? null)
      setAuditHasPriorPage(Boolean(cursor))
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null
      setCorrelationId(res?.correlationId ?? null)
      setAuditsError(res?.status === 422
        ? 'Invalid audit filter values (check ISO-8601 UTC timestamps and ensure from < to).'
        : 'Could not load redacted audit events.')
    } finally { setAuditsLoading(false) }
  }, [authedFetch])

  useEffect(() => {
    void loadAccounts()
    void loadAudits(EMPTY_FILTERS)
  }, [loadAccounts, loadAudits])

  async function toggleAccount(account: AccountControlView) {
    setBusyId(account.accountId); setError(''); setNotice(''); setCorrelationId(null)
    const nextEnabled = !account.enabled
    const reasonCode: ReasonCode = nextEnabled ? 'ACCESS_RESTORED' : disableReason
    try {
      const result = await authedFetch<AccountResultView>(`admin/accounts/${account.accountId}`, {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          enabled: nextEnabled,
          expectedSessionEpoch: account.sessionEpoch,
          reasonCode,
        }),
      })
      setLastAuditId(result.auditId)
      setNotice(`Account updated (${nextEnabled ? 'enabled' : 'disabled'}) and audited.`)
      await Promise.all([loadAccounts(), loadAudits(appliedFilters)])
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null
      setCorrelationId(res?.correlationId ?? null)
      setError(res?.status === 409 && res.detail?.errorCode === 'INVALID_STATE'
        ? 'Action blocked: cannot disable the final enabled administrator or repeat the same state.'
        : res?.status === 409 ? 'Session epoch conflict. Reload accounts before retrying.'
        : 'Could not apply account moderation.')
    } finally { setBusyId(null) }
  }

  function applyAuditFilters(event: FormEvent) {
    event.preventDefault()
    const next = { ...filters }
    setAppliedFilters(next)
    void loadAudits(next)
  }

  function clearAuditFilters() {
    setFilters(EMPTY_FILTERS)
    setAppliedFilters(EMPTY_FILTERS)
    void loadAudits(EMPTY_FILTERS)
  }

  return <div className="grid gap-6">
    <h1>Admin workspace</h1>
    <AlertBanner tone="info">Scoped moderation controls and append-only redacted audit history (no raw CV access).</AlertBanner>
    {notice && <AlertBanner tone="success">{notice}</AlertBanner>}
    {error && <AlertBanner tone="error">{error}</AlertBanner>}

    <Card>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2>Account controls</h2>
        <div className="flex flex-wrap items-center gap-2">
          <label htmlFor="disable-reason" className="text-sm font-medium">Disable reason</label>
          <select id="disable-reason" className="rounded-r-sm border border-border-strong px-3 py-2"
            value={disableReason} onChange={e => setDisableReason(e.target.value as ReasonCode)}>
            <option value="POLICY_VIOLATION">POLICY_VIOLATION</option>
            <option value="SYNTHETIC_CHECK_FAILED">SYNTHETIC_CHECK_FAILED</option>
          </select>
          <Button variant="secondary" disabled={accountsLoading || busyId !== null} onClick={() => void loadAccounts()}>Reload</Button>
          {accountHasPriorPage && (
            <Button variant="secondary" disabled={accountsLoading || busyId !== null} onClick={() => void loadAccounts()}>First page</Button>
          )}
          {accountCursor && (
            <Button variant="secondary" disabled={accountsLoading || busyId !== null} onClick={() => void loadAccounts(accountCursor)}>Next accounts page</Button>
          )}
        </div>
      </div>
      {accountsLoading ? <p className="mt-4" aria-busy="true">Loading accounts…</p>
        : accountsError ? <div className="mt-4 grid gap-3">
            <AlertBanner tone="error">{accountsError}</AlertBanner>
            <div><Button variant="secondary" onClick={() => void loadAccounts()}>Retry accounts</Button></div>
          </div>
        : accounts.length === 0 ? <p className="mt-4 text-text-secondary">No accounts found.</p>
        : (
        <table className="mt-4 w-full border-collapse text-left text-sm">
          <thead>
            <tr className="border-b border-border">
              <th scope="col" className="py-2 pr-3">Account</th>
              <th scope="col" className="py-2 pr-3">Role</th>
              <th scope="col" className="py-2 pr-3">Status</th>
              <th scope="col" className="py-2 pr-3">Epoch</th>
              <th scope="col" className="py-2">Action</th>
            </tr>
          </thead>
          <tbody>
            {accounts.map(acct => {
              const shortId = acct.accountId.slice(0, 8)
              return <tr key={acct.accountId} className="border-b border-border">
                <td className="py-2 pr-3 font-mono">{shortId}…</td>
                <td className="py-2 pr-3"><StatusBadge status={acct.role} /></td>
                <td className="py-2 pr-3">{acct.enabled ? 'Enabled' : 'Disabled'}</td>
                <td className="py-2 pr-3 font-mono">{acct.sessionEpoch}</td>
                <td className="py-2">
                  <Button variant={acct.enabled ? 'destructive' : 'primary'}
                    loading={busyId === acct.accountId}
                    disabled={busyId !== null}
                    aria-label={`${acct.enabled ? 'Disable' : 'Restore'} account ${shortId}`}
                    onClick={() => void toggleAccount(acct)}>
                    {acct.enabled ? 'Disable' : 'Restore'}
                  </Button>
                </td>
              </tr>
            })}
          </tbody>
        </table>
      )}
    </Card>

    <Card>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2>Redacted audit events</h2>
        <div className="flex items-center gap-2">
          {auditHasPriorPage && (
            <Button variant="secondary" disabled={auditsLoading} onClick={() => void loadAudits(appliedFilters)}>First audit page</Button>
          )}
          {auditCursor && (
            <Button variant="secondary" disabled={auditsLoading} onClick={() => void loadAudits(appliedFilters, auditCursor)}>Next page</Button>
          )}
        </div>
      </div>

      <form onSubmit={applyAuditFilters} noValidate className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <div className="grid gap-1">
          <label htmlFor="audit-action" className="text-xs font-medium">Action</label>
          <input id="audit-action" className="rounded-r-sm border border-border-strong px-3 py-2 text-sm"
            placeholder="ACCOUNT_DISABLED" value={filters.action}
            onChange={e => setFilters(prev => ({ ...prev, action: e.target.value }))} />
        </div>
        <div className="grid gap-1">
          <label htmlFor="audit-target" className="text-xs font-medium">Opaque target token</label>
          <input id="audit-target" className="rounded-r-sm border border-border-strong px-3 py-2 text-sm font-mono"
            placeholder="account_..." value={filters.targetToken}
            onChange={e => setFilters(prev => ({ ...prev, targetToken: e.target.value }))} />
        </div>
        <div className="grid gap-1">
          <label htmlFor="audit-from" className="text-xs font-medium">From (UTC ISO-8601)</label>
          <input id="audit-from" className="rounded-r-sm border border-border-strong px-3 py-2 text-sm font-mono"
            placeholder="2026-12-01T00:00:00Z" value={filters.from}
            onChange={e => setFilters(prev => ({ ...prev, from: e.target.value }))} />
        </div>
        <div className="grid gap-1">
          <label htmlFor="audit-to" className="text-xs font-medium">To (UTC ISO-8601)</label>
          <input id="audit-to" className="rounded-r-sm border border-border-strong px-3 py-2 text-sm font-mono"
            placeholder="2026-12-02T00:00:00Z" value={filters.to}
            onChange={e => setFilters(prev => ({ ...prev, to: e.target.value }))} />
        </div>
        <div className="flex items-center gap-2 sm:col-span-2 lg:col-span-4">
          <Button type="submit" variant="primary" disabled={auditsLoading}>Apply filters</Button>
          <Button type="button" variant="secondary" disabled={auditsLoading} onClick={clearAuditFilters}>Clear filters</Button>
        </div>
      </form>

      {auditsLoading ? <p className="mt-4" aria-busy="true">Loading audit events…</p>
        : auditsError ? <div className="mt-4 grid gap-3">
            <AlertBanner tone="error">{auditsError}</AlertBanner>
            <div><Button variant="secondary" onClick={() => void loadAudits(appliedFilters)}>Retry audit events</Button></div>
          </div>
        : audits.length === 0 ? <p className="mt-4 text-text-secondary">No audit events recorded yet.</p>
        : (
        <table className="mt-4 w-full border-collapse text-left text-sm">
          <thead>
            <tr className="border-b border-border">
              <th scope="col" className="py-2 pr-3">Action</th>
              <th scope="col" className="py-2 pr-3">Target</th>
              <th scope="col" className="py-2 pr-3">Reason</th>
              <th scope="col" className="py-2">Occurred</th>
            </tr>
          </thead>
          <tbody>
            {audits.map(ev => <tr key={ev.auditId} className="border-b border-border">
              <td className="py-2 pr-3 font-medium">{ev.action}</td>
              <td className="py-2 pr-3 font-mono">{ev.targetKind}:{ev.targetToken}</td>
              <td className="py-2 pr-3">{ev.reasonCode}</td>
              <td className="py-2 font-mono">{ev.occurredAt}</td>
            </tr>)}
          </tbody>
        </table>
      )}
    </Card>
    {(lastAuditId || correlationId) && (
      <TechnicalDetailsDrawer auditId={lastAuditId ?? undefined} correlationId={correlationId ?? undefined} />
    )}
  </div>
}
