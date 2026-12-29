"use client"

import { useCallback, useEffect, useState } from "react"
import Link from "next/link"
import { useQuery } from "@tanstack/react-query"
import { MapIcon } from "lucide-react"

import { api, type Source } from "@/lib/api"
import { Header } from "@/components/app/header"
import { ChatPanel } from "@/components/chat/chat-panel"
import { useFilesInFront } from "@/components/chat/use-files-in-front"
import { useRepoFiles } from "@/components/repos/use-repo-files"
import { buttonVariants } from "@/components/ui/button"
import { updateWorld } from "@/components/world/store"
import { WorldFiles, WorldLabels, WorldSlot } from "@/components/world/world"

const nothing = () => {}

export const useDemo = () => useQuery({ queryKey: ["demo"], queryFn: api.demo })

/** The chat page for one repo, for people without an account. */
export function DemoScreen() {
  const { data: demo, error, isPending } = useDemo()
  const [activity, setActivity] = useState<{ busy: boolean; sources: Source[] }>({ busy: false, sources: [] })
  const onActivity = useCallback((busy: boolean, sources: Source[]) => setActivity({ busy, sources }), [])
  const inFront = useFilesInFront(activity.sources)
  const links = useRepoFiles(demo?.repo, api.demoFiles)
  const files = demo?.repo.fileCount ?? 0
  useEffect(
    () => updateWorld({ files, indexed: 1, busy: activity.busy, matches: inFront.length }),
    [files, activity.busy, inFront.length]
  )

  return (
    <>
      <Header>
        {demo && (
          <Link
            href="/demo/overview"
            aria-label="Overview"
            title="Overview"
            className={buttonVariants({ variant: "ghost" })}
          >
            <MapIcon />
            <span className="hidden sm:inline">Overview</span>
          </Link>
        )}
      </Header>
      {demo ? (
        <div className="flex min-h-0 flex-1">
          <ChatPanel
            repo={demo.repo}
            demo={demo}
            conversationId={null}
            onConversation={nothing}
            onActivity={onActivity}
            firstQuestion=""
            onNewChat={nothing}
          />
          <WorldSlot name="sphere" className="hidden w-[42%] shrink-0 lg:block" />
          <div className="hidden lg:contents">
            <WorldLabels files={inFront} />
            <WorldFiles files={links} />
          </div>
        </div>
      ) : (
        <main className="flex flex-1 flex-col items-center justify-center gap-4 p-6 text-center">
          <p className="text-sm text-muted-foreground">{isPending ? "Loading" : error?.message}</p>
          {!isPending && (
            <Link href="/signup" className={buttonVariants()}>
              Sign up to add your own repo
            </Link>
          )}
        </main>
      )}
    </>
  )
}
