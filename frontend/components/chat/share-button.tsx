"use client"

import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { CheckIcon, CopyIcon, Share2Icon } from "lucide-react"

import { api } from "@/lib/api"
import { Button } from "@/components/ui/button"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@/components/ui/dialog"
import { Input } from "@/components/ui/input"
import { Spinner } from "@/components/ui/spinner"

export function ShareButton({ repoId, chatId, busy }: { repoId: string; chatId: string; busy: boolean }) {
  const client = useQueryClient()
  const chats = useQuery({ queryKey: ["conversations", repoId], queryFn: () => api.conversations(repoId) })
  const token = chats.data?.find((chat) => chat.id === chatId)?.shareToken
  const link = token ? `${window.location.origin}/share/${token}` : ""
  const refresh = () => client.invalidateQueries({ queryKey: ["conversations", repoId] })
  const share = useMutation({ mutationFn: () => api.share(chatId), onSuccess: refresh })
  const stop = useMutation({ mutationFn: () => api.stopSharing(chatId), onSuccess: refresh })
  const [copied, setCopied] = useState(false)
  const working = share.isPending || stop.isPending
  const error = share.error ?? stop.error

  return (
    <Dialog
      onOpenChange={() => {
        setCopied(false)
        share.reset()
        stop.reset()
      }}
    >
      <DialogTrigger
        render={<Button variant="ghost" aria-label="Share this chat" title="Share this chat" disabled={busy} />}
      >
        <Share2Icon />
        <span className="hidden sm:inline">Share</span>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Share this chat</DialogTitle>
          <DialogDescription>
            Anyone with the link can read the questions and answers that are here now. Your name is not shown, and
            later messages stay private until you add them. The link works until the chat is deleted.
          </DialogDescription>
        </DialogHeader>
        {link && (
          <div className="flex gap-2">
            <Input readOnly value={link} aria-label="Link to this chat" onFocus={(event) => event.target.select()} />
            <Button
              onClick={() =>
                // Some browsers refuse. The link can then still be selected and copied by hand.
                navigator.clipboard.writeText(link).then(() => setCopied(true), () => setCopied(false))
              }
            >
              {copied ? <CheckIcon /> : <CopyIcon />}
              {copied ? "Copied" : "Copy"}
            </Button>
          </div>
        )}
        {error && (
          <p role="alert" className="text-sm text-destructive">
            {error.message}
          </p>
        )}
        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant={link ? "outline" : "default"}
            disabled={working || chats.isPending}
            onClick={() => share.mutate()}
          >
            {share.isPending && <Spinner />}
            {link ? "Add the newest messages" : "Create link"}
          </Button>
          {link && (
            <Button variant="destructive" disabled={working} onClick={() => stop.mutate()}>
              {stop.isPending && <Spinner />}
              Stop sharing
            </Button>
          )}
          {link && share.isSuccess && (
            <p role="status" className="text-sm text-muted-foreground">
              Up to date
            </p>
          )}
        </div>
      </DialogContent>
    </Dialog>
  )
}
