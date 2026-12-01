import type { ReactNode } from 'react'
import { AdminModerationWorkspace } from '../features/admin/AdminModerationWorkspace'
import { AccountAccess } from '../features/auth/AccountAccess'
import { home, useAuth, type Role } from '../features/auth/AuthProvider'
import { CandidateProfileWorkspace } from '../features/profiles/CandidateProfileWorkspace'
import { Link, Route, Routes } from 'react-router-dom'
import { Card } from '../components/ui/Card'
import { StatusBadge } from '../components/ui/StatusBadge'

function Foundation({ title, description }: { title: string; description: string }) {
  return <><h1>{title}</h1><Card><h2>In development</h2><p>{description}</p></Card></>
}
function RecruiterContext() {
  const { actor } = useAuth()
  return <div className="grid gap-6">
    <h1>Recruiter workspace</h1>
    <Card>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2>Authenticated recruiter context</h2>
        {actor && <StatusBadge status={actor.role} />}
      </div>
      {actor && <p className="mt-2 text-sm text-text-secondary">Account ID: <span className="font-mono">{actor.accountId}</span></p>}
      <p className="mt-3 text-sm text-text-secondary">
        Company memberships, job publishing, and recruitment pipelines open in TG-019 through TG-022.
      </p>
    </Card>
  </div>
}
function Workspace({ role, title, children }: { role: Role; title: string; children: ReactNode }) {
  const { actor } = useAuth()
  if (actor?.role === role) return <>{children}</>
  return <><h1>{title}</h1><Card>{actor
    ? <><h2>Access restricted</h2><Link to={home[actor.role]}>Return to your workspace</Link></>
    : <><h2>Sign in required</h2><Link to="/auth">Go to account access</Link></>}</Card></>
}
export function WorkspaceRoutes() {
  return <Routes>
    <Route path="/" element={<Foundation title="Job directory" description="Public job listings will appear here once job publishing is available." />} />
    <Route path="/jobs/:jobId" element={<Foundation title="Job details" description="Published job details will be available when the directory opens." />} />
    <Route path="/auth" element={<AccountAccess />} />
    <Route path="/candidate" element={<Workspace role="CANDIDATE" title="Candidate workspace"><CandidateProfileWorkspace /></Workspace>} />
    <Route path="/recruiter" element={<Workspace role="RECRUITER" title="Recruiter workspace"><RecruiterContext /></Workspace>} />
    <Route path="/admin" element={<Workspace role="ADMIN" title="Admin workspace"><AdminModerationWorkspace /></Workspace>} />
    <Route path="*" element={<><h1>Page not found</h1><Link className="text-violet-dark underline" to="/">Return to job directory</Link></>} />
  </Routes>
}
