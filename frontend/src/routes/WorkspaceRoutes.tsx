import type { ReactNode } from 'react'
import { AdminModerationWorkspace } from '../features/admin/AdminModerationWorkspace'
import { AccountAccess } from '../features/auth/AccountAccess'
import { home, useAuth, type Role } from '../features/auth/AuthProvider'
import { PublicJobDetail } from '../features/jobs/PublicJobDetail'
import { PublicJobDirectory } from '../features/jobs/PublicJobDirectory'
import { CandidateProfileWorkspace } from '../features/profiles/CandidateProfileWorkspace'
import { RecruiterWorkspace } from '../features/recruitment/RecruiterWorkspace'
import { Link, Route, Routes } from 'react-router-dom'
import { Card } from '../components/ui/Card'

function Workspace({ role, title, children }: { role: Role; title: string; children: ReactNode }) {
  const { actor } = useAuth()
  if (actor?.role === role) return <>{children}</>
  return <><h1>{title}</h1><Card>{actor
    ? <><h2>Access restricted</h2><Link to={home[actor.role]}>Return to your workspace</Link></>
    : <><h2>Sign in required</h2><Link to="/auth">Go to account access</Link></>}</Card></>
}
export function WorkspaceRoutes() {
  return <Routes>
    <Route path="/" element={<PublicJobDirectory />} />
    <Route path="/jobs/:jobId" element={<PublicJobDetail />} />
    <Route path="/auth" element={<AccountAccess />} />
    <Route path="/candidate" element={<Workspace role="CANDIDATE" title="Candidate workspace"><CandidateProfileWorkspace /></Workspace>} />
    <Route path="/recruiter" element={<Workspace role="RECRUITER" title="Recruiter workspace"><RecruiterWorkspace /></Workspace>} />
    <Route path="/admin" element={<Workspace role="ADMIN" title="Admin workspace"><AdminModerationWorkspace /></Workspace>} />
    <Route path="*" element={<><h1>Page not found</h1><Link className="text-violet-dark underline" to="/">Return to job directory</Link></>} />
  </Routes>
}
