"use client"

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { PinIcon, PlusIcon, Trash2Icon } from "lucide-react"

import { api } from "@/lib/api"
import { cn } from "@/lib/utils"
import { Button } from "@/components/ui/button"
import { toast } from "@/components/ui/toast"

/** The warning starts this many chats before the limit. */
const WARN_BEFORE = 5

/** On a computer, a button leaves its room to the title until the row is used. */
const HOVER_ONLY = "md:hidden md:group-focus-within:inline-flex md:group-hover:inline-flex"

export function ConversationList({
  repoId,
  selected,
  onOpen,
}: {
  repoId: string
  selected: string | null
  onOpen: (id: string | null) => void
}) {
  const client = useQueryClient()
  const { data } = useQuery({
    queryKey: ["conversations", repoId],
    queryFn: () => api.conversations(repoId),
  })
  const limits = useQuery({ queryKey: ["conversations", "limits"], queryFn: api.chatLimits }).data
  const refresh = () => client.invalidateQueries({ queryKey: ["conversations"] })
  const keep = useMutation({
    mutationFn: ({ id, kept }: { id: string; kept: boolean }) => api.setKept(id, kept),
    onSuccess: refresh,
    onError: (error) => toast.add({ type: "error", title: error.message }),
  })
  const remove = useMutation({
    mutationFn: api.deleteConversation,
    onSuccess: (_, id) => {
      if (id === selected) onOpen(null)
      return refresh()
    },
    onError: (error) => toast.add({ type: "error", title: error.message }),
  })

  const nearLimit = limits !== undefined && limits.chats >= limits.maxChats - WARN_BEFORE
  const note = limits && limits.chats > 0 && (
    <p className={cn("px-2.5 text-xs text-pretty", nearLimit ? "mb-2" : "mt-2 text-muted-foreground")}>
      {limits.next
        ? `You have ${limits.chats} of ${limits.maxChats} chats. A new chat deletes your oldest one: ${limits.next}`
        : nearLimit
          ? `You have ${limits.chats} of ${limits.maxChats} chats. After that, each new chat deletes the oldest one you do not keep.`
          : `Chats are deleted ${limits.keepDays} days after the last question. You can keep ${limits.maxKept}.`}
    </p>
  )

  return (
    <nav aria-label="Chats" className="flex flex-col gap-1">
      <Button variant="outline" className="mb-2 justify-start" onClick={() => onOpen(null)}>
        <PlusIcon />
        New chat
      </Button>
      {nearLimit && note}
      {data?.map((conversation) => (
        <div
          key={conversation.id}
          className={cn(
            "group flex items-center rounded-lg hover:bg-muted",
            conversation.id === selected && "bg-muted"
          )}
        >
          <button
            className="flex min-w-0 flex-1 flex-col rounded-lg px-2.5 py-1.5 text-left text-sm outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
            aria-current={conversation.id === selected}
            title={conversation.title}
            onClick={() => onOpen(conversation.id)}
          >
            <span className="truncate">{conversation.title}</span>
            <span className="text-xs text-muted-foreground">
              {conversation.expiresAt ? `Deletes on ${day(conversation.expiresAt)}` : conversation.kept && "Kept"}
            </span>
          </button>
          <Button
            variant="ghost"
            size="icon-sm"
            className={cn(
              !conversation.kept && HOVER_ONLY
            )}
            disabled={keep.isPending}
            aria-pressed={conversation.kept}
            aria-label={`Keep chat: ${conversation.title}`}
            title={conversation.kept ? "Stop keeping" : "Keep"}
            onClick={() => keep.mutate({ id: conversation.id, kept: !conversation.kept })}
          >
            <PinIcon className={cn(conversation.kept && "fill-current")} />
          </Button>
          <Button
            variant="ghost"
            size="icon-sm"
            className={HOVER_ONLY}
            disabled={remove.isPending}
            aria-label={`Delete chat: ${conversation.title}`}
            title="Delete chat"
            onClick={() => remove.mutate(conversation.id)}
          >
            <Trash2Icon />
          </Button>
        </div>
      ))}
      {!nearLimit && note}
    </nav>
  )
}

function day(date: string) {
  return new Date(date).toLocaleDateString("en-GB", { day: "numeric", month: "short" })
}
