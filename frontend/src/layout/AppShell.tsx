import { AuthProvider, useAuth } from '../features/auth/AuthProvider'
import { StatusBadge } from '../components/ui/StatusBadge'
import { Button } from '../components/ui/Button'
import { useEffect, useRef, useState } from 'react'
import { NavLink, useLocation } from 'react-router-dom'
import { BriefcaseBusiness, CircleUserRound, Compass, Fingerprint, FlaskConical, Menu, Network, Shield, X } from 'lucide-react'
import { HealthStatusWidget } from './HealthStatusWidget'
import { WorkspaceRoutes } from '../routes/WorkspaceRoutes'

const destinations = [
  ['/', 'Job directory', Compass], ['/auth', 'Account access', Fingerprint],
  ['/candidate', 'Candidate', CircleUserRound], ['/recruiter', 'Recruiter', BriefcaseBusiness],
  ['/admin', 'Admin', Shield],
] as const

function Navigation({ close }: { close?: () => void }) {
  return <>
    <div className="flex items-center gap-3 px-3 py-5 font-display text-xl font-bold">
      <Network aria-hidden="true" className="text-cyan" />TalentGraph AI
    </div>
    <nav aria-label="Workspace" className="mt-5 grid gap-1">
      {destinations.map(([to, label, Icon]) => <NavLink end to={to} key={to} onClick={close}
        className={({isActive}) => 'nav-link ' + (isActive ? 'bg-violet-dark' : 'hover:bg-navy-deep')}>
        <Icon size={18} aria-hidden="true" />{label}
      </NavLink>)}
    </nav>
  </>
}

export function AppShell() { return <AuthProvider><Shell /></AuthProvider> }

function Shell() {
  const { actor, signOut } = useAuth()
  const [leaving, setLeaving] = useState(false)
  const [logoutError, setLogoutError] = useState(false)
  async function logout() {
    setLeaving(true); setLogoutError(false)
    try { await signOut() } catch { setLogoutError(true) } finally { setLeaving(false) }
  }
  const dialog = useRef<HTMLDialogElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)
  const [open, setOpen] = useState(false)
  const { pathname } = useLocation()
  const area = destinations.find(([to]) => to === pathname && ['/candidate','/recruiter','/admin'].includes(to))
  const close = () => dialog.current?.close()
  useEffect(() => {
    const desktop = window.matchMedia('(min-width: 768px)')
    const resized = () => { if (desktop.matches && dialog.current?.open) dialog.current.close() }
    desktop.addEventListener('change', resized)
    return () => desktop.removeEventListener('change', resized)
  }, [])
  const mobileLinks = actor
    ? [
        destinations[0],
        actor.role === 'CANDIDATE' ? destinations[2] : actor.role === 'RECRUITER' ? destinations[3] : destinations[4],
        destinations[1],
      ]
    : [destinations[0], destinations[1]]
  return <div className="min-h-screen md:grid md:grid-cols-[256px_minmax(0,1fr)]">
    <a href="#main-content" className="skip">Skip to main content</a>
    <aside className="side hidden md:block"><Navigation /></aside>
    <dialog ref={dialog} id="mobile-navigation" aria-label="Workspace navigation" className="side drawer"
      onCancel={event => { event.preventDefault(); close() }}
      onClose={() => { setOpen(false); trigger.current?.focus() }}>
      <button className="close-menu" aria-label="Close navigation" onClick={close}><X /></button>
      <Navigation close={close} />
    </dialog>
    <div className="min-w-0">
      <header className="flex min-h-16 flex-wrap items-center gap-3 border-b border-border bg-surface px-4 py-2 md:px-8">
        <button ref={trigger} aria-label="Open navigation" aria-haspopup="dialog" aria-controls="mobile-navigation"
          aria-expanded={open} className="grid size-11 place-items-center md:hidden"
          onClick={() => { dialog.current?.showModal(); setOpen(true) }}><Menu aria-hidden="true" /></button>
        <span className="font-medium">{area?.[1] ?? 'Public'} area</span>
        <span className="chip ml-auto bg-lavender text-violet-dark"><FlaskConical size={15} aria-hidden="true" />Synthetic data only</span>
        {actor && <><StatusBadge status={actor.role} /><Button variant="secondary" loading={leaving} onClick={logout}>Sign out</Button></>}
        {logoutError && <span role="alert">Sign-out failed. Try again.</span>}
      </header>
      <main id="main-content" tabIndex={-1} className="mx-auto grid max-w-6xl gap-6 px-4 py-8 pb-[calc(6rem+env(safe-area-inset-bottom))] md:px-8 md:py-12 md:pb-12">
        <WorkspaceRoutes /><HealthStatusWidget />
      </main>
      <nav aria-label="Quick navigation"
        className="fixed inset-x-0 bottom-0 z-20 flex items-center justify-around border-t border-border bg-surface px-2 py-2 pb-[max(0.5rem,env(safe-area-inset-bottom))] md:hidden">
        {mobileLinks.map(([to, label, Icon]) => (
          <NavLink end to={to} key={`mob-${to}`}
            className={({ isActive }) =>
              'flex min-h-11 min-w-16 flex-col items-center justify-center gap-0.5 rounded-r-sm px-2 text-xs font-medium ' +
              (isActive ? 'bg-lavender text-violet-dark' : 'text-text-secondary hover:bg-surface-subtle')}>
            <Icon size={16} aria-hidden="true" />
            <span>{label}</span>
          </NavLink>
        ))}
      </nav>
    </div>
  </div>
}
