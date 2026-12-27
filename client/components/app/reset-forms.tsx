"use client"

import { useState } from "react"
import Link from "next/link"
import { useRouter } from "next/navigation"
import { useMutation, useQuery } from "@tanstack/react-query"

import { api } from "@/lib/api"
import { AuthFrame } from "@/components/app/auth-frame"
import { PasswordField } from "@/components/app/password-field"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Spinner } from "@/components/ui/spinner"

const linkStyle = "self-start text-sm font-medium text-link underline-offset-4 hover:underline"

/** Asks for an email with a reset link. */
export function ForgotPassword() {
  const [email, setEmail] = useState("")
  const { data: login } = useQuery({ queryKey: ["login-info"], queryFn: api.loginInfo })
  const send = useMutation({ mutationFn: api.forgotPassword })
  const back = (
    <Link href="/login" className={linkStyle}>
      Back to log in
    </Link>
  )

  if (send.isSuccess) {
    return (
      <AuthFrame
        title="Check your email"
        intro={`If ${send.variables} has a DevPilot password, a link to change it is on its way. It works for one hour.`}
      >
        {back}
      </AuthFrame>
    )
  }
  if (login && !login.passwordReset) {
    return (
      <AuthFrame
        title="Forgot password"
        intro="DevPilot cannot send reset emails yet. Ask the DevPilot admin for a reset link."
      >
        {back}
      </AuthFrame>
    )
  }
  return (
    <AuthFrame title="Forgot password" intro="Enter your email address to get a link for a new password.">
      <form
        className="rise flex flex-col gap-4 [--delay:80ms]"
        onSubmit={(event) => {
          event.preventDefault()
          send.mutate(email.trim())
        }}
      >
        <div className="flex flex-col gap-2">
          <Label htmlFor="email">Email address</Label>
          <Input
            id="email"
            type="email"
            autoComplete="username"
            className="h-11 text-base md:text-base"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            maxLength={100}
            required
          />
        </div>
        {send.isError && (
          <p role="alert" className="text-sm text-pretty text-destructive">
            {send.error.message}
          </p>
        )}
        <Button type="submit" className="h-11 text-base" disabled={send.isPending}>
          {send.isPending && <Spinner className="size-5" />}
          Send link
        </Button>
      </form>
      {back}
    </AuthFrame>
  )
}

/** Opened from the reset link, which has a secret token after the #. */
export function ResetPassword() {
  const router = useRouter()
  const [password, setPassword] = useState("")
  const save = useMutation({
    mutationFn: () => api.resetPassword({ token: window.location.hash.slice(1), password }),
    onSuccess: () => router.replace("/login?reset=1"),
  })
  const waiting = save.isPending || save.isSuccess

  return (
    <AuthFrame title="Choose a new password" intro="You will be logged out on all your devices.">
      <form
        className="rise flex flex-col gap-4 [--delay:80ms]"
        onSubmit={(event) => {
          event.preventDefault()
          if (!waiting) save.mutate()
        }}
      >
        <PasswordField label="New password" value={password} onChange={setPassword} isNew />
        {save.isError && (
          <p role="alert" className="text-sm text-pretty text-destructive">
            {save.error.message}
          </p>
        )}
        <Button type="submit" className="h-11 text-base" disabled={waiting}>
          {waiting && <Spinner className="size-5" />}
          Save password
        </Button>
      </form>
      <Link href="/forgot-password" className={linkStyle}>
        Get a new link
      </Link>
    </AuthFrame>
  )
}
