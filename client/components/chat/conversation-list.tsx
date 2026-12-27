"use client"

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { PlusIcon, Trash2Icon } from "lucide-react"

import { api } from "@/lib/api"
import { cn } from "@/lib/utils"
import { Button } from "@/components/ui/button"
import { toast } from "@/components/ui/toast"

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
  const remove = useMutation({
    mutationFn: api.deleteConversation,
    onSuccess: (_, id) => {
      if (id === selected) onOpen(null)
      return client.invalidateQueries({ queryKey: ["conversations", repoId] })
    },
    onError: (error) => toast.add({ type: "error", title: error.message }),
  })

  return (
    <nav aria-label="Chats" className="flex flex-col gap-1">
      <Button variant="outline" className="mb-2 justify-start" onClick={() => onOpen(null)}>
        <PlusIcon />
        New chat
      </Button>
      {data?.map((conversation) => (
        <div
          key={conversation.id}
          className={cn(
            "group flex items-center rounded-lg hover:bg-muted",
            conversation.id === selected && "bg-muted"
          )}
        >
          <button
            className="min-w-0 flex-1 truncate rounded-lg px-2.5 py-1.5 text-left text-sm outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
            aria-current={conversation.id === selected}
            title={conversation.title}
            onClick={() => onOpen(conversation.id)}
          >
            {conversation.title}
          </button>
          <Button
            variant="ghost"
            size="icon-sm"
            className="md:opacity-0 md:group-hover:opacity-100 md:focus-visible:opacity-100"
            disabled={remove.isPending}
            aria-label={`Delete chat: ${conversation.title}`}
            title="Delete chat"
            onClick={() => remove.mutate(conversation.id)}
          >
            <Trash2Icon />
          </Button>
        </div>
      ))}
    </nav>
  )
}
