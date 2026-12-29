"use client"

import { useCallback, useEffect, useState } from "react"
import Link from "next/link"
import { useQuery } from "@tanstack/react-query"
import { MapIcon, PanelLeftIcon } from "lucide-react"

import { api, type Source } from "@/lib/api"
import { Header } from "@/components/app/header"
import { ChatPanel } from "@/components/chat/chat-panel"
import { ConversationList } from "@/components/chat/conversation-list"
import { ShareButton } from "@/components/chat/share-button"
import { useFilesInFront } from "@/components/chat/use-files-in-front"
import { useRepoFiles } from "@/components/repos/use-repo-files"
import { Button, buttonVariants } from "@/components/ui/button"
import { Sheet, SheetContent, SheetHeader, SheetTitle, SheetTrigger } from "@/components/ui/sheet"
import { updateWorld } from "@/components/world/store"
import { WorldFiles, WorldLabels, WorldSlot } from "@/components/world/world"

export function ChatScreen({ repoId }: { repoId: string }) {
  const repo = useQuery({ queryKey: ["repo", repoId], queryFn: () => api.repo(repoId) })
  const [selected, setSelected] = useState<string | null>(null)
  // A new key gives a fresh panel when the user switches chats, but not when a new chat gets its id.
  const [panel, setPanel] = useState(0)
  const [firstQuestion, setFirstQuestion] = useState("")
  const [menuOpen, setMenuOpen] = useState(false)
  const [activity, setActivity] = useState<{ busy: boolean; sources: Source[] }>({ busy: false, sources: [] })
  const onActivity = useCallback((busy: boolean, sources: Source[]) => setActivity({ busy, sources }), [])

  const inFront = useFilesInFront(activity.sources)
  const links = useRepoFiles(repo.data)
  const files = repo.data?.fileCount ?? 0
  useEffect(
    () => updateWorld({ files, indexed: 1, busy: activity.busy, matches: inFront.length }),
    [files, activity.busy, inFront.length]
  )

  function open(id: string | null, question = "") {
    setFirstQuestion(question)
    setSelected(id)
    setPanel((value) => value + 1)
    setMenuOpen(false)
  }

  const list = <ConversationList repoId={repoId} selected={selected} onOpen={(id) => open(id)} />

  return (
    <>
      <Header>
        {repo.data && (
          <>
            <Sheet open={menuOpen} onOpenChange={setMenuOpen}>
              <SheetTrigger
                render={<Button variant="ghost" size="icon" className="md:hidden" aria-label="Show chats" />}
              >
                <PanelLeftIcon />
              </SheetTrigger>
              <SheetContent side="left">
                <SheetHeader>
                  <SheetTitle>Chats</SheetTitle>
                </SheetHeader>
                <div className="min-h-0 flex-1 overflow-y-auto px-3 pb-3">{list}</div>
              </SheetContent>
            </Sheet>
            <a
              href={`https://github.com/${repo.data.owner}/${repo.data.name}`}
              target="_blank"
              rel="noreferrer"
              className="min-w-0 truncate text-sm text-muted-foreground hover:text-foreground"
            >
              {repo.data.owner}/{repo.data.name}
            </a>
            {repo.data.status === "READY" && (
              <div className="ml-auto flex shrink-0 items-center gap-1">
                <Link
                  href={`/repos/${repoId}/overview`}
                  aria-label="Overview"
                  title="Overview"
                  className={buttonVariants({ variant: "ghost" })}
                >
                  <MapIcon />
                  <span className="hidden sm:inline">Overview</span>
                </Link>
                {selected && <ShareButton key={selected} repoId={repoId} chatId={selected} busy={activity.busy} />}
              </div>
            )}
          </>
        )}
      </Header>
      {repo.data?.status === "READY" ? (
        <div className="flex min-h-0 flex-1">
          <aside className="hidden w-64 shrink-0 overflow-y-auto border-r p-3 md:block">{list}</aside>
          <ChatPanel
            key={panel}
            repo={repo.data}
            conversationId={selected}
            onConversation={setSelected}
            onActivity={onActivity}
            firstQuestion={firstQuestion}
            onNewChat={(question) => open(null, question)}
          />
          <WorldSlot name="sphere" className="hidden w-[36%] shrink-0 lg:block" />
          <div className="hidden lg:contents">
            <WorldLabels files={inFront} />
            <WorldFiles files={links} />
          </div>
        </div>
      ) : (
        <main className="flex flex-1 flex-col items-center justify-center gap-4 p-6 text-center">
          <p className="text-sm text-muted-foreground">
            {repo.isPending
              ? "Loading"
              : (repo.error?.message ?? "This repo is not ready for questions yet.")}
          </p>
          <Link href="/dashboard" className={buttonVariants({ variant: "outline" })}>
            Back to your repos
          </Link>
        </main>
      )}
    </>
  )
}
