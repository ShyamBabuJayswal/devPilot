"use client"

import { useEffect } from "react"
import Link from "next/link"
import { useRouter } from "next/navigation"
import { LayoutGridIcon, ShieldIcon } from "lucide-react"

import { RequireUser, useUser } from "@/components/app/session"
import { buttonVariants } from "@/components/ui/button"
import { Spinner } from "@/components/ui/spinner"
import { useToastManager } from "@/components/ui/toast"
import { cn } from "@/lib/utils"

/** Remembers whether the person pressed Log in or Sign up while they are away at GitHub or Google. */
export const INTENT = "devpilot-intent"

export function AfterLogin({ account }: { account?: "new" | "existing" }) {
  // The shared "toast" object loses messages sent while the page is still starting, so use the hook here.
  const { add } = useToastManager()

  // Both buttons do the same, so say what happened when it is not what the person asked for.
  useEffect(() => {
    const intent = sessionStorage.getItem(INTENT)
    sessionStorage.removeItem(INTENT)
    if (intent === "signup" && account === "existing") {
      add({ type: "info", title: "You already have an account, so you are logged in to it." })
    } else if (intent === "login" && account === "new") {
      add({ type: "info", title: "You had no account yet, so a new one was created." })
    }
  }, [account, add])

  return (
    <RequireUser>
      <Choice />
    </RequireUser>
  )
}

/** The admin chooses where to go. Everyone else goes straight to their repos. */
function Choice() {
  const router = useRouter()
  const { data: user } = useUser()
  const admin = user?.admin ?? false

  useEffect(() => {
    if (!admin) router.replace("/dashboard")
  }, [admin, router])

  if (!admin) {
    return (
      <div className="flex flex-1 items-center justify-center">
        <Spinner />
      </div>
    )
  }
  return (
    <main className="m-auto flex w-full max-w-sm flex-col gap-6 px-4 py-10">
      <div className="rise flex flex-col gap-2">
        <h1 className="title">Continue as</h1>
        <p className="text-pretty text-muted-foreground">
          You are logged in as {user?.displayName}. You can switch later from your account menu.
        </p>
      </div>
      <div className="rise flex flex-col gap-3 [--delay:80ms]">
        <Link href="/admin" className={cn(buttonVariants(), "h-11 text-base")}>
          <ShieldIcon className="size-5" />
          Admin
        </Link>
        <Link href="/dashboard" className={cn(buttonVariants({ variant: "outline" }), "h-11 text-base")}>
          <LayoutGridIcon className="size-5" />
          User
        </Link>
      </div>
    </main>
  )
}
