"use client"

import { useMutation, useQueryClient } from "@tanstack/react-query"

import { api, type HelpMessage } from "@/lib/api"
import { Button, buttonVariants } from "@/components/ui/button"
import { toast } from "@/components/ui/toast"

export function HelpRow({ message }: { message: HelpMessage }) {
  const client = useQueryClient()
  const setResolved = useMutation({
    mutationFn: (resolved: boolean) => api.setHelpResolved(message.id, resolved),
    onSuccess: () => client.invalidateQueries({ queryKey: ["admin", "help"] }),
    onError: (error) => toast.add({ type: "error", title: error.message }),
  })
  const sent = new Date(message.createdAt).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" })

  return (
    <article className="flex flex-col gap-3 rounded-xl border bg-background p-4">
      <div>
        <h2 className="font-medium break-words">{message.displayName}</h2>
        <p className="text-sm break-words text-muted-foreground">
          {message.email}, {sent}
          {message.resolved && ", done"}
        </p>
      </div>
      <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{message.message}</p>
      <div className="flex flex-wrap gap-2">
        <a
          href={`mailto:${encodeURIComponent(message.email)}?subject=${encodeURIComponent("Your DevPilot question")}`}
          className={buttonVariants({ variant: "outline" })}
        >
          Reply by email
        </a>
        <Button
          variant="ghost"
          disabled={setResolved.isPending}
          onClick={() => setResolved.mutate(!message.resolved)}
        >
          {message.resolved ? "Open again" : "Mark as done"}
        </Button>
      </div>
    </article>
  )
}
