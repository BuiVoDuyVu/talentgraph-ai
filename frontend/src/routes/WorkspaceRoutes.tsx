import { Link, Route, Routes } from 'react-router-dom'
import { Card } from '../components/ui/Card'

function Foundation({ title, description }: { title: string; description: string }) {
  return <><h1>{title}</h1><Card><h2>In development</h2><p>{description}</p></Card></>
}
export function WorkspaceRoutes() {
  return <Routes>
    <Route path="/" element={<Foundation title="Job directory" description="Public job listings will appear here once job publishing is available." />} />
    <Route path="/jobs/:jobId" element={<Foundation title="Job details" description="Published job details will be available when the directory opens." />} />
    <Route path="/auth" element={<Foundation title="Account access" description="Sign-in and registration are scheduled for the identity milestone." />} />
    <Route path="/candidate" element={<Foundation title="Candidate workspace" description="Profile editing and application tracking will open with the candidate workflow." />} />
    <Route path="/recruiter" element={<Foundation title="Recruiter workspace" description="Job publishing and application review will open with the recruitment workflow." />} />
    <Route path="/admin" element={<Foundation title="Admin workspace" description="Administrative tools will open when access controls are available." />} />
    <Route path="*" element={<><h1>Page not found</h1><Link className="text-violet-dark underline" to="/">Return to job directory</Link></>} />
  </Routes>
}
