"use client"

import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"

import { api, isRunning } from "@/lib/api"
import { RepoRow } from "@/components/repos/repo-row"
import { useRepoFiles } from "@/components/repos/use-repo-files"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Skeleton } from "@/components/ui/skeleton"
import { Spinner } from "@/components/ui/spinner"
import { updateWorld } from "@/components/world/store"
import { WorldFiles, WorldSlot } from "@/components/world/world"

export function Dashboard() {
  const client = useQueryClient()
  const [url, setUrl] = useState("")
  const [pointed, setPointed] = useState<string | null>(null)
  const repos = useQuery({
    queryKey: ["repos"],
    queryFn: api.repos,
    refetchInterval: (query) => (query.state.data?.some(isRunning) ? 1500 : false),
  })
  const people = useQuery({ queryKey: ["user-count"], queryFn: api.userCount }).data?.users
  const add = useMutation({
    mutationFn: api.addRepo,
    onSuccess: (repo) => {
      setUrl("")
      setPointed(repo.id)
      return client.invalidateQueries({ queryKey: ["repos"] })
    },
  })

  // The 3D tower has one sheet for each file of this repo.
  const shown = repos.data?.find((repo) => repo.id === pointed) ?? repos.data?.[0]
  const links = useRepoFiles(shown)
  const reading = shown ? isRunning(shown) : false
  const files = shown?.fileCount ?? 0
  const indexed = !reading ? 1 : shown?.totalChunks ? shown.indexedChunks / shown.totalChunks : 0
  useEffect(() => updateWorld({ files, indexed, busy: reading, matches: 0 }), [files, indexed, reading])

  return (
    <div className="mx-auto grid w-full max-w-[88rem] flex-1 grid-cols-1 gap-6 px-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)] lg:px-12">
      <WorldSlot
        name={files ? "tower" : "storm"}
        className="h-[34svh] lg:sticky lg:top-0 lg:order-last lg:h-[calc(100svh-3.5rem)]"
      />
      <WorldFiles files={links} />
      <main className="flex min-w-0 flex-col gap-8 pb-10 lg:min-h-[calc(100svh-3.5rem)] lg:pt-14">
        <section className="flex flex-col gap-3">
          <h1 className="title">Your repos</h1>
          <form
            className="flex flex-col gap-2 sm:flex-row"
            onSubmit={(event) => {
              event.preventDefault()
              if (url.trim()) add.mutate(url.trim())
            }}
          >
            <Input
              className="h-11 bg-background text-base sm:flex-1"
              value={url}
              onChange={(event) => {
                setUrl(event.target.value)
                add.reset()
              }}
              placeholder="https://github.com/owner/repo"
              aria-label="GitHub repo link"
              aria-invalid={add.isError}
              aria-describedby={add.isError ? "add-error" : undefined}
              maxLength={300}
            />
            <Button type="submit" size="lg" className="h-11 px-5" disabled={add.isPending || !url.trim()}>
              {add.isPending && <Spinner />}
              Add repo
            </Button>
          </form>
          {add.isError && (
            <p id="add-error" role="alert" className="text-sm text-destructive">
              {add.error.message}
            </p>
          )}
        </section>

        <section className="flex flex-col gap-2">
          {repos.isPending && <Skeleton className="h-24 w-full" />}
          {repos.isError && (
            <p role="alert" className="text-sm text-destructive">
              {repos.error.message}
            </p>
          )}
          {repos.data?.length === 0 && (
            <p className="py-4 text-muted-foreground">
              No repos yet. Paste a public GitHub link above to add your first one.
            </p>
          )}
          {repos.data?.map((repo) => (
            <RepoRow
              key={repo.id}
              repo={repo}
              shown={repo.id === shown?.id}
              onShow={() => setPointed(repo.id)}
            />
          ))}
        </section>

        {people !== undefined && (
          <p className="mt-auto text-sm text-muted-foreground tabular-nums">
            {people.toLocaleString("en")} {people === 1 ? "person uses" : "people use"} DevPilot
          </p>
        )}
      </main>
    </div>
  )
}
