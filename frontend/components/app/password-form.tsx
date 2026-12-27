"use client"

import { useState } from "react"
import Link from "next/link"
import { useMutation, useQueryClient } from "@tanstack/react-query"

import { api, DEACTIVATED, type SignUp } from "@/lib/api"
import type { Waiting } from "@/components/app/code-form"
import { PasswordField } from "@/components/app/password-field"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Spinner } from "@/components/ui/spinner"

/** Logs in or signs up with an email address. The page notices the new user and moves on by itself. */
export function PasswordForm({
  mode,
  disabled,
  earlier,
  onCode,
}: {
  mode: "login" | "signup"
  disabled: boolean
  /** What was typed before, when the user comes back to change it. */
  earlier?: SignUp
  /** Called when a code was sent to the email address. */
  onCode: (waiting: Waiting) => void
}) {
  const client = useQueryClient()
  const signup = mode === "signup"
  const [name, setName] = useState(earlier?.name ?? "")
  const [email, setEmail] = useState(earlier?.email ?? "")
  const [password, setPassword] = useState("")
  const start = useMutation({
    mutationFn: () => (signup ? api.signUp({ name, email, password }) : api.logIn({ email, password })),
    onSuccess: (result) => {
      if ("pendingId" in result) onCode({ id: result.pendingId, details: { name, email, password } })
      else client.setQueryData(["me"], result)
    },
  })
  const waiting = start.isPending || start.isSuccess

  return (
    <form
      className="flex flex-col gap-4"
      onSubmit={(event) => {
        event.preventDefault()
        if (!waiting) start.mutate()
      }}
    >
      {signup && (
        <div className="flex flex-col gap-2">
          <Label htmlFor="name">Name</Label>
          <Input
            id="name"
            autoComplete="name"
            className="h-11 text-base md:text-base"
            value={name}
            onChange={(event) => setName(event.target.value)}
            maxLength={100}
            required
          />
        </div>
      )}
      <div className="flex flex-col gap-2">
        <Label htmlFor="email">Email address</Label>
        <Input
          id="email"
          type="email"
          autoComplete={signup ? "email" : "username"}
          className="h-11 text-base md:text-base"
          value={email}
          onChange={(event) => setEmail(event.target.value)}
          maxLength={100}
          required
        />
      </div>
      <PasswordField value={password} onChange={setPassword} isNew={signup} />
      {!signup && (
        <Link
          href="/forgot-password"
          className="self-start text-sm font-medium text-link underline-offset-4 hover:underline"
        >
          Forgot password?
        </Link>
      )}
      {start.isError && (
        <p role="alert" className="text-sm text-pretty text-destructive">
          {start.error.message === DEACTIVATED ? "Your account is deactivated. Try a new account." : start.error.message}
        </p>
      )}
      <Button type="submit" className="h-11 text-base" disabled={disabled || waiting}>
        {waiting && <Spinner className="size-5" />}
        {signup ? "Create account" : "Log in"}
      </Button>
    </form>
  )
}
