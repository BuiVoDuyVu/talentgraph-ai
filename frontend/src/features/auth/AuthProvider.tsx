import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { ApiFailure, apiFetchWithMeta, type ApiMeta, type ApiOptions } from '../../lib/api'
import { connectSession } from './sessionClient'
import type { Actor, Grant } from './session'

export { credentials, type Actor, type Role } from './session'
export const home = { CANDIDATE: '/candidate', RECRUITER: '/recruiter', ADMIN: '/admin' }

type AuthedOptions = Omit<ApiOptions, 'bearerToken'>

type Auth = {
  actor: Actor | null
  refreshSession: () => Promise<Grant>
  signIn: (login: string, password: string) => Promise<void>
  signOut: () => Promise<void>
  authedFetch: <T>(route: string, options?: AuthedOptions) => Promise<T>
  authedFetchWithMeta: <T>(route: string, options?: AuthedOptions) => Promise<ApiMeta<T>>
}
const Context = createContext<Auth | null>(null)
export function useAuth() {
  const auth = useContext(Context)
  if (!auth) throw new Error('AuthProvider required')
  return auth
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [grant, setGrant] = useState<Grant | null>(null)
  const current = useRef<Grant | null>(null)
  const client = useRef<ReturnType<typeof connectSession> | null>(null)
  const flight = useRef<Promise<Grant> | null>(null)
  const path = useLocation().pathname
  const navigate = useNavigate()
  const navigation = useRef(navigate)
  navigation.current = navigate

  useEffect(() => {
    let active = true
    function publish(next: Grant | null) {
      if (!active) return
      current.current = next
      setGrant(next)
    }
    const connection = connectSession(publish)
    client.current = connection
    void connection.execute({kind:'current'}).then(publish, () => {})
    return () => { active = false; connection.close(); client.current = null }
  }, [])

  const refreshSession = useCallback(() => {
    if (flight.current) return flight.current
    const connection = client.current
    if (!connection) return Promise.reject(new ApiFailure('Session connection closed.', 0))
    flight.current = connection.execute({kind:'refresh', token:current.current?.accessToken})
      .then(next => {
        if (!next) throw new ApiFailure('Session expired.', 401)
        return next
      }).catch((error: unknown) => {
        if (error instanceof ApiFailure && error.status === 401) {
          current.current = null
          setGrant(null)
          navigation.current('/auth', {replace:true})
        }
        throw error
      }).finally(() => { flight.current = null })
    return flight.current
  }, [])

  useEffect(() => {
    if (!current.current && Object.values(home).includes(path)) void refreshSession().catch(() => {})
  }, [path, refreshSession])

  useEffect(() => {
    if (!grant) return
    const timer = window.setTimeout(() => {
      if (current.current?.accessToken !== grant.accessToken) return
      void refreshSession().catch(() => { current.current = null; setGrant(null) })
    }, Math.max(0, Date.parse(grant.expiresAt) - Date.now() - 30_000))
    return () => window.clearTimeout(timer)
  }, [grant, refreshSession])

  async function signIn(login: string, password: string) {
    const next = await client.current!.execute({kind:'login', login, password})
    if (next) navigate(home[next.actor.role], { replace:true })
  }

  async function signOut() {
    await client.current!.execute({kind:'logout', token:current.current?.accessToken})
    navigate('/auth', {replace:true})
  }

  const authedFetchWithMeta = useCallback(async <T,>(route: string, options: AuthedOptions = {}): Promise<ApiMeta<T>> => {
    const token = current.current?.accessToken ?? (await refreshSession()).accessToken
    try {
      return await apiFetchWithMeta<T>(route, { ...options, bearerToken: token })
    } catch (error) {
      if (error instanceof ApiFailure && error.status === 401) {
        const renewed = await refreshSession()
        try {
          return await apiFetchWithMeta<T>(route, { ...options, bearerToken: renewed.accessToken })
        } catch (secondError) {
          if (secondError instanceof ApiFailure && secondError.status === 401) {
            current.current = null
            setGrant(null)
            navigation.current('/auth', { replace: true })
          }
          throw secondError
        }
      }
      throw error
    }
  }, [refreshSession])

  const authedFetch = useCallback(async <T,>(route: string, options: AuthedOptions = {}): Promise<T> => {
    return (await authedFetchWithMeta<T>(route, options)).data
  }, [authedFetchWithMeta])

  return <Context.Provider value={{ actor: grant?.actor ?? null, refreshSession, signIn, signOut, authedFetch, authedFetchWithMeta }}>{children}</Context.Provider>
}
