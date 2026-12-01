import { AccountAccess } from '../features/auth/AccountAccess'
import { home, useAuth, type Role } from '../features/auth/AuthProvider'
import { Link, Route, Routes } from 'react-router-dom'
import { Card } from '../components/ui/Card'

function Foundation({ title, description }: { title: string; description: string }) {
  return <><h1>{title}</h1><Card><h2>In development</h2><p>{description}</p></Card></>
}
function Workspace({ role, title, description }: { role: Role; title: string; description: string }) {
  const { actor } = useAuth()
  if (actor?.role === role) return <Foundation title={title} description={description} />
  return <><h1>{title}</h1><Card>{actor
    ? <><h2>Access restricted</h2><Link to={home[actor.role]}>Return to your workspace</Link></>
    : <><h2>Sign in required</h2><Link to="/auth">Go to account access</Link></>}</Card></>
}
export function WorkspaceRoutes() {
  return <Routes>
    <Route path="/" element={<Foundation title="Job directory" description="Public job listings will appear here once job publishing is available." />} />
    <Route path="/jobs/:jobId" element={<Foundation title="Job details" description="Published job details will be available when the directory opens." />} />
    <Route path="/auth" element={<AccountAccess />} />
    <Route path="/candidate" element={<Workspace role="CANDIDATE" title="Candidate workspace" description="Profile editing and application tracking will open with the candidate workflow." />} />
    <Route path="/recruiter" element={<Workspace role="RECRUITER" title="Recruiter workspace" description="Job publishing and application review will open with the recruitment workflow." />} />
    <Route path="/admin" element={<Workspace role="ADMIN" title="Admin workspace" description="Administrative tools will open when access controls are available." />} />
    <Route path="*" element={<><h1>Page not found</h1><Link className="text-violet-dark underline" to="/">Return to job directory</Link></>} />
  </Routes>
}
