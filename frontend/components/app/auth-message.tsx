"use client"

import { Suspense } from "react"
import { useSearchParams } from "next/navigation"

import { DEACTIVATED, EMAIL_TAKEN } from "@/lib/api"
import { Alert, AlertDescription } from "@/components/ui/alert"

function Message({ problem, notice }: { problem?: string; notice?: string }) {
  if (problem) {
    return (
      <Alert variant="destructive" className="rise">
        <AlertDescription>{problem}</AlertDescription>
      </Alert>
    )
  }
  return (
    notice && (
      <p role="status" className="rise rounded-lg bg-muted px-3 py-2 text-sm">
        {notice}
      </p>
    )
  )
}

/** The backend and other pages say in the address why they sent the person here. */
function FromAddress({ problem }: { problem?: string }) {
  const params = useSearchParams()
  const error = params.get("error")
  const loginProblem =
    error === DEACTIVATED
      ? "Your account is deactivated. Try a new account."
      : error === EMAIL_TAKEN
        ? "An account with this email address already exists. Log in with your password."
        : error
          ? "The login was not finished. Please try again."
          : undefined
  const notice = params.get("signed_out")
    ? "You have signed out."
    : params.get("reset")
      ? "Your password is changed. Log in with the new one."
      : undefined
  return <Message problem={problem ?? loginProblem} notice={notice} />
}

/**
 * What the person should know before logging in or signing up. Only this part waits for the address, so the rest of the
 * page can be built in advance and shown at once.
 */
export function AuthMessage({ mode, problem }: { mode: "login" | "signup"; problem?: string }) {
  if (mode === "signup") return <Message problem={problem} />
  return (
    <Suspense fallback={<Message problem={problem} />}>
      <FromAddress problem={problem} />
    </Suspense>
  )
}
