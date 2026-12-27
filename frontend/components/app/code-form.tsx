"use client"

import { useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"

import { api, type SignUp } from "@/lib/api"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Spinner } from "@/components/ui/spinner"

/** A sign up that waits for the code from the email. */
export type Waiting = { id: string; details: SignUp }

/** Finishes a sign up. The account is made only when the code is right. */
export function CodeForm({ waiting, onBack }: { waiting: Waiting; onBack: () => void }) {
  const client = useQueryClient()
  const [id, setId] = useState(waiting.id)
  const [code, setCode] = useState("")
  const verify = useMutation({
    mutationFn: () => api.verifyEmail({ id, code }),
    onSuccess: (user) => client.setQueryData(["me"], user),
  })
  const again = useMutation({
    mutationFn: () => api.signUp(waiting.details),
    onSuccess: (result) => {
      if ("pendingId" in result) {
        setId(result.pendingId)
        setCode("")
        verify.reset()
      } else {
        client.setQueryData(["me"], result)
      }
    },
  })
  const busy = verify.isPending || verify.isSuccess || again.isPending
  const problem = verify.error ?? again.error

  return (
    <form
      className="flex flex-col gap-4"
      onSubmit={(event) => {
        event.preventDefault()
        if (!busy) verify.mutate()
      }}
    >
      <div className="flex flex-col gap-2">
        <Label htmlFor="code">Code</Label>
        <Input
          id="code"
          inputMode="numeric"
          autoComplete="one-time-code"
          className="h-11 text-base tabular-nums md:text-base"
          value={code}
          onChange={(event) => setCode(event.target.value.replace(/\D/g, "").slice(0, 6))}
          pattern="[0-9]{6}"
          title="The 6 digits from the email"
          autoFocus
          required
        />
      </div>
      {problem ? (
        <p role="alert" className="text-sm text-pretty text-destructive">
          {problem.message}
        </p>
      ) : (
        again.isSuccess && (
          <p role="status" className="text-sm text-muted-foreground">
            A new code is on its way. The old one does not work any more.
          </p>
        )
      )}
      <Button type="submit" className="h-11 text-base" disabled={busy}>
        {(verify.isPending || verify.isSuccess) && <Spinner className="size-5" />}
        Create account
      </Button>
      <div className="flex flex-wrap gap-2">
        <Button type="button" variant="outline" disabled={busy} onClick={() => again.mutate()}>
          {again.isPending && <Spinner />}
          Send a new code
        </Button>
        <Button type="button" variant="ghost" disabled={busy} onClick={onBack}>
          Change email address
        </Button>
      </div>
    </form>
  )
}
