"use client"

import { useEffect } from "react"
import Link from "next/link"
import { useQuery } from "@tanstack/react-query"

import { api, ApiError, type Overview, type Place, type Repo } from "@/lib/api"
import { Header } from "@/components/app/header"
import { useDemo } from "@/components/demo/demo-screen"
import { Diagram } from "@/components/overview/diagram"
import { PathLink } from "@/components/overview/path-link"
import { useRepoFiles } from "@/components/repos/use-repo-files"
import { Button, buttonVariants } from "@/components/ui/button"
import { Spinner } from "@/components/ui/spinner"
import { updateWorld } from "@/components/world/store"
import { WorldFiles, WorldSlot } from "@/components/world/world"

export function RepoOverview({ repoId }: { repoId: string }) {
  const repo = useQuery({ queryKey: ["repo", repoId], queryFn: () => api.repo(repoId) })
  return <OverviewScreen repo={repo.data} error={repo.error} chat={`/repos/${repoId}`} />
}

export function DemoOverview() {
  const demo = useDemo()
  return <OverviewScreen demo repo={demo.data?.repo} error={demo.error} chat="/demo" />
}

function OverviewScreen({
  repo,
  error,
  chat,
  demo = false,
}: {
  repo: Repo | undefined
  error: Error | null
  /** The page to ask questions on. */
  chat: string
  demo?: boolean
}) {
  const overview = useQuery({
    queryKey: ["overview", repo?.id, repo?.commitSha],
    queryFn: () => (demo ? api.demoOverview() : api.overview(repo!.id)),
    enabled: repo?.status === "READY",
    staleTime: Infinity,
    // Writing an overview uses the free AI, so only a lost connection is tried again.
    retry: (count, cause) => count < 1 && cause instanceof ApiError && cause.status === 0,
  })
  const links = useRepoFiles(repo, demo ? api.demoFiles : api.files)
  const files = repo?.fileCount ?? 0
  useEffect(
    () => updateWorld({ files, indexed: 1, busy: overview.isFetching, matches: 0 }),
    [files, overview.isFetching]
  )
  const problem =
    error ?? overview.error ?? (repo && repo.status !== "READY" ? new Error("This repo is not ready yet.") : null)

  return (
    <>
      <Header />
      {repo && overview.data ? (
        <Content repo={repo} overview={overview.data} chat={chat} links={links} />
      ) : (
        <main className="flex flex-1 flex-col items-center justify-center gap-4 p-6 text-center">
          {problem ? (
            <>
              <p role="alert" className="text-sm text-muted-foreground">
                {problem.message}
              </p>
              <div className="flex gap-2">
                {overview.isError && (
                  <Button onClick={() => overview.refetch()} disabled={overview.isFetching}>
                    {overview.isFetching && <Spinner />}
                    Try again
                  </Button>
                )}
                <Link href={error ? "/" : chat} className={buttonVariants({ variant: "outline" })}>
                  {error ? "Back" : "Open chat"}
                </Link>
              </div>
            </>
          ) : (
            <p role="status" className="flex items-center gap-2 text-sm text-muted-foreground">
              <Spinner />
              {repo ? "Writing the overview. The first time can take up to a minute" : "Loading"}
            </p>
          )}
        </main>
      )}
    </>
  )
}

function Content({
  repo,
  overview,
  chat,
  links,
}: {
  repo: Repo
  overview: Overview
  chat: string
  links: { text: string; href: string }[]
}) {
  return (
    <main className="mx-auto flex w-full max-w-[88rem] flex-1 flex-col gap-14 px-4 pb-16 lg:px-12">
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <WorldSlot name="tower" className="h-[28svh] lg:order-last lg:h-auto lg:min-h-[30rem]" />
        <WorldFiles files={links} />
        <section className="rise flex min-w-0 flex-col items-start gap-6 lg:justify-center lg:py-14">
          <h1 className="title break-words">How {repo.name} works</h1>
          <p className="max-w-prose text-pretty text-muted-foreground">{overview.summary}</p>
          {overview.start.length > 0 && (
            <div className="flex w-full flex-col gap-3">
              <h2 className="font-medium">Start reading here</h2>
              <ol className="flex flex-col gap-3">
                {overview.start.map((place, index) => (
                  <li key={place.path} className="flex gap-3 text-sm">
                    <span className="w-4 shrink-0 text-muted-foreground tabular-nums">{index + 1}</span>
                    <PlaceText repo={repo} place={place} />
                  </li>
                ))}
              </ol>
            </div>
          )}
          <Link href={chat} className={buttonVariants({ size: "lg", className: "h-11 px-5" })}>
            Ask about {repo.name}
          </Link>
        </section>
      </div>
      <section className="flex flex-col gap-4">
        <h2 className="text-2xl font-medium tracking-[-0.02em]">How the parts connect</h2>
        <Diagram repo={repo} overview={overview} />
      </section>
      {overview.folders.length > 0 && (
        <section className="flex flex-col gap-4">
          <h2 className="text-2xl font-medium tracking-[-0.02em]">What is where</h2>
          <ul className="grid gap-x-8 gap-y-4 text-sm md:grid-cols-2">
            {overview.folders.map((place) => (
              <li key={place.path}>
                <PlaceText repo={repo} place={place} />
              </li>
            ))}
          </ul>
        </section>
      )}
      <p className="text-sm text-muted-foreground">
        An AI wrote this overview from the code, so check important details in the files.
      </p>
    </main>
  )
}

function PlaceText({ repo, place }: { repo: Repo; place: Place }) {
  return (
    <div className="flex min-w-0 flex-col items-start gap-1">
      <PathLink repo={repo} path={place.path} file={place.file} />
      <p className="text-pretty text-muted-foreground">{place.text}</p>
    </div>
  )
}
