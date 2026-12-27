"use client"

import { useEffect } from "react"
import { useRouter } from "next/navigation"
import { useQuery } from "@tanstack/react-query"

import { api, ApiError, DEACTIVATED } from "@/lib/api"
import { Button } from "@/components/ui/button"
import { Spinner } from "@/components/ui/spinner"

export function useUser() {
  return useQuery({ queryKey: ["me"], queryFn: api.me, staleTime: 60_000 })
}

/** Shows its content only to people who are logged in, and sends everyone else to the login page. */
export function RequireUser({ children }: { children: React.ReactNode }) {
  const router = useRouter()
  const { data, error, refetch } = useUser()
  const loggedOut = error instanceof ApiError && error.status === 401

  const loginPage = error?.message === DEACTIVATED ? `/login?error=${DEACTIVATED}` : "/login"

  useEffect(() => {
    if (loggedOut) router.replace(loginPage)
  }, [loggedOut, loginPage, router])

  if (error && !loggedOut) {
    return (
      <div className="flex flex-1 flex-col items-center justify-center gap-4 p-6 text-center">
        <p className="text-sm text-muted-foreground">{error.message}</p>
        <Button variant="outline" onClick={() => refetch()}>
          Try again
        </Button>
      </div>
    )
  }
  if (!data || loggedOut) {
    return (
      <div className="flex flex-1 items-center justify-center">
        <Spinner />
      </div>
    )
  }
  return children
}

/** Hides admin pages from everyone else. The backend also refuses to send them any admin data. */
export function RequireAdmin({ children }: { children: React.ReactNode }) {
  return (
    <RequireUser>
      <AdminOnly>{children}</AdminOnly>
    </RequireUser>
  )
}

function AdminOnly({ children }: { children: React.ReactNode }) {
  const router = useRouter()
  const { data: user } = useUser()

  useEffect(() => {
    if (user && !user.admin) router.replace("/dashboard")
  }, [user, router])

  return user?.admin ? children : null
}
