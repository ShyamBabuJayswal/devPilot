"use client"

import { useState } from "react"
import Link from "next/link"
import { useMutation } from "@tanstack/react-query"

import { api } from "@/lib/api"
import { useUser } from "@/components/app/session"
import { Button, buttonVariants } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Spinner } from "@/components/ui/spinner"
import { Textarea } from "@/components/ui/textarea"

export function HelpForm() {
  const { data: user } = useUser()
  const [email, setEmail] = useState(user && user.provider !== "GITHUB" ? user.userName : "")
  const [message, setMessage] = useState("")
  const send = useMutation({ mutationFn: api.sendHelp, onSuccess: () => setMessage("") })

  if (send.isSuccess) {
    return (
      <main className="mx-auto flex w-full max-w-xl flex-1 flex-col gap-6 px-4 py-10 lg:py-14">
        <div role="status" className="rise flex flex-col gap-2">
          <h1 className="title">Message sent</h1>
          <p className="break-words text-pretty text-muted-foreground">
            The reply will come to {send.variables.email}.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Link href="/dashboard" className={buttonVariants()}>
            Back to your repos
          </Link>
          <Button variant="outline" onClick={() => send.reset()}>
            Write another message
          </Button>
        </div>
      </main>
    )
  }
  return (
    <main className="mx-auto flex w-full max-w-xl flex-1 flex-col gap-8 px-4 py-10 lg:py-14">
      <div className="rise flex flex-col gap-2">
        <h1 className="title">Help</h1>
        <p className="text-pretty text-muted-foreground">
          Ask a question or report a problem. Say what you did and what happened.
        </p>
      </div>
      <form
        className="rise flex flex-col gap-5 [--delay:80ms]"
        onSubmit={(event) => {
          event.preventDefault()
          send.mutate({ email: email.trim(), message: message.trim() })
        }}
      >
        <div className="flex flex-col gap-2">
          <Label htmlFor="help-message">Your message</Label>
          <Textarea
            id="help-message"
            className="min-h-40 text-base"
            value={message}
            onChange={(event) => setMessage(event.target.value)}
            maxLength={4000}
            required
          />
        </div>
        <div className="flex flex-col gap-2">
          <Label htmlFor="help-email">Email address for the reply</Label>
          <Input
            id="help-email"
            type="email"
            autoComplete="email"
            className="h-11 text-base"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            maxLength={200}
            required
          />
        </div>
        {send.isError && (
          <p role="alert" className="text-sm text-destructive">
            {send.error.message}
          </p>
        )}
        <Button
          type="submit"
          size="lg"
          className="h-11 px-5 sm:self-start"
          disabled={send.isPending || !message.trim() || !email.trim()}
        >
          {send.isPending && <Spinner />}
          Send message
        </Button>
      </form>
    </main>
  )
}
