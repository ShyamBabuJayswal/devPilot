"use client"

import Link from "next/link"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { RefreshCwIcon, Trash2Icon } from "lucide-react"

import { api, isRunning, type Repo } from "@/lib/api"
import { cn } from "@/lib/utils"
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from "@/components/ui/alert-dialog"
import { Button, buttonVariants } from "@/components/ui/button"
import { Progress } from "@/components/ui/progress"
import { toast } from "@/components/ui/toast"

function statusText(repo: Repo) {
  switch (repo.status) {
    case "PENDING":
      return "Waiting to start"
    case "DOWNLOADING":
      return "Downloading code"
    case "INDEXING":
      return `Reading ${repo.fileCount} files`
    case "FAILED":
      return repo.errorMessage ?? "Indexing failed"
    case "READY":
      return (
        [repo.language, `${repo.fileCount} files`].filter(Boolean).join(", ") +
        (repo.truncated ? ". Too large to read completely, so the most useful files were read" : "")
      )
  }
}

export function RepoRow({
  repo,
  shown,
  onShow,
}: {
  repo: Repo
  /** This repo is the one standing in the 3D world. */
  shown: boolean
  onShow: () => void
}) {
  const client = useQueryClient()
  const refresh = () => client.invalidateQueries({ queryKey: ["repos"] })
  const onError = (error: Error) => toast.add({ type: "error", title: error.message })
  const reindex = useMutation({ mutationFn: () => api.reindexRepo(repo.id), onSuccess: refresh, onError })
  const remove = useMutation({ mutationFn: () => api.deleteRepo(repo.id), onSuccess: refresh, onError })
  const running = isRunning(repo)
  const fullName = `${repo.owner}/${repo.name}`

  return (
    <article
      onPointerEnter={onShow}
      onFocus={onShow}
      className={cn(
        "rise flex flex-col gap-3 rounded-xl border p-4 transition-colors",
        shown ? "bg-muted" : "bg-background"
      )}
    >
      <div className="flex flex-wrap items-start gap-3">
        <div className="min-w-0 flex-1 basis-64">
          <h2 className="font-medium break-words">{fullName}</h2>
          {repo.description && (
            <p className="line-clamp-2 text-sm text-muted-foreground">{repo.description}</p>
          )}
          <p
            className={
              repo.status === "FAILED"
                ? "mt-1 text-sm text-destructive"
                : "mt-1 text-sm text-muted-foreground tabular-nums"
            }
          >
            {statusText(repo)}
          </p>
        </div>
        <div className="flex items-center gap-1">
          {repo.status === "READY" && (
            <>
              <Link href={`/repos/${repo.id}`} className={buttonVariants()}>
                Open chat
              </Link>
              <Link href={`/repos/${repo.id}/overview`} className={buttonVariants({ variant: "outline" })}>
                Overview
              </Link>
            </>
          )}
          <Button
            variant="ghost"
            size="icon"
            disabled={running || reindex.isPending}
            onClick={() => reindex.mutate()}
            aria-label={`Index ${fullName} again`}
            title="Get the latest code and index again"
          >
            <RefreshCwIcon />
          </Button>
          <AlertDialog>
            <AlertDialogTrigger
              render={
                <Button
                  variant="ghost"
                  size="icon"
                  disabled={remove.isPending}
                  aria-label={`Remove ${fullName}`}
                  title="Remove"
                />
              }
            >
              <Trash2Icon />
            </AlertDialogTrigger>
            <AlertDialogContent>
              <AlertDialogHeader>
                <AlertDialogTitle>Remove {fullName}?</AlertDialogTitle>
                <AlertDialogDescription>
                  Your chats about this repo will be deleted too. The repo on GitHub is not affected.
                </AlertDialogDescription>
              </AlertDialogHeader>
              <AlertDialogFooter>
                <AlertDialogCancel>Keep</AlertDialogCancel>
                <AlertDialogAction variant="destructive" onClick={() => remove.mutate()}>
                  Remove
                </AlertDialogAction>
              </AlertDialogFooter>
            </AlertDialogContent>
          </AlertDialog>
        </div>
      </div>
      {running && (
        <Progress
          aria-label={`Indexing ${fullName}`}
          value={repo.status === "INDEXING" ? (100 * repo.indexedChunks) / repo.totalChunks : null}
        />
      )}
    </article>
  )
}
