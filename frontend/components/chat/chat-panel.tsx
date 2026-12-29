"use client"

import { useEffect, useRef, useState } from "react"
import Link from "next/link"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { ArrowUpIcon, RotateCwIcon, SquareIcon } from "lucide-react"

import { api, ApiError, ask, askDemo, type Demo, type Message, type Repo, type Source } from "@/lib/api"
import { useUser } from "@/components/app/session"
import { Answer, Question } from "@/components/chat/answer"
import { IssueForm } from "@/components/chat/issue-form"
import { Button, buttonVariants } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { Switch } from "@/components/ui/switch"
import { Textarea } from "@/components/ui/textarea"

const EXAMPLES = [
  "What does this project do?",
  "How is the code organised?",
  "How do I run it on my computer?",
]

/** Remembers whether answers should open more files. */
const DEEP = "devpilot-deep"

export function ChatPanel({
  repo,
  demo,
  conversationId,
  onConversation,
  onActivity,
  firstQuestion,
  onNewChat,
}: {
  repo: Repo
  /** Set for people without an account, who can only ask a few questions. */
  demo?: Demo
  conversationId: string | null
  onConversation: (id: string) => void
  /** Reports the newest answer's sources, and whether an answer is on its way. */
  onActivity: (busy: boolean, sources: Source[]) => void
  /** Text to start the question box with. */
  firstQuestion: string
  /** Opens an empty chat with this question ready to send. */
  onNewChat: (question: string) => void
}) {
  const client = useQueryClient()
  // The chat this panel was opened with. New messages are added below its saved ones.
  const [openedId] = useState(conversationId)
  const saved = useQuery({
    queryKey: ["messages", openedId],
    queryFn: () => api.messages(openedId!),
    enabled: openedId !== null,
    staleTime: Infinity,
    gcTime: 0,
  })
  const [added, setAdded] = useState<Message[]>([])
  const [question, setQuestion] = useState(firstQuestion)
  const [error, setError] = useState<string | null>(null)
  /** Answers that were written again. An answer comes back if that fails. */
  const [replaced, setReplaced] = useState<string[]>([])
  const [full, setFull] = useState(false)
  const [limited, setLimited] = useState(false)
  const [deep, setDeep] = useState(() => !demo && localStorage.getItem(DEEP) === "on")
  const [busy, setBusy] = useState(false)
  const request = useRef<AbortController | null>(null)
  const scroller = useRef<HTMLDivElement>(null)
  const followsEnd = useRef(true)

  const messages = [...(saved.data ?? []), ...added].filter((message) => !replaced.includes(message.id))
  const loading = openedId !== null && saved.isPending

  const last = messages.at(-1)
  const asked = messages.at(-2)
  const sources = last?.sources
  useEffect(() => onActivity(busy, sources ?? []), [onActivity, busy, sources])

  useEffect(() => () => request.current?.abort(), [])
  useEffect(() => {
    if (followsEnd.current) scroller.current?.scrollTo({ top: scroller.current.scrollHeight })
  }, [messages.length, added])

  async function submit(text: string, old?: Message) {
    const value = text.trim()
    if (!value || busy || loading || saved.isError) return
    const controller = new AbortController()
    request.current = controller
    const answerId = crypto.randomUUID()
    const update = (change: (answer: Message) => Message) =>
      setAdded((list) => list.map((item) => (item.id === answerId ? change(item) : item)))

    followsEnd.current = true
    setBusy(true)
    setError(null)
    setFull(false)
    setLimited(false)
    if (old) setReplaced((ids) => [...ids, old.id])
    else setQuestion("")
    setAdded((list) => [
      ...list,
      ...(old ? [] : [{ id: crypto.randomUUID(), role: "USER" as const, content: value, sources: [] }]),
      { id: answerId, role: "ASSISTANT", content: "", sources: [] },
    ])
    try {
      const events = {
        onConversation: (conversation: { id: string }) => {
          onConversation(conversation.id)
          client.invalidateQueries({ queryKey: ["conversations"] })
        },
        onStep: (step: string) => update((item) => ({ ...item, steps: [...(item.steps ?? []), step] })),
        onSources: (sources: Source[]) => update((item) => ({ ...item, sources })),
        onText: (chunk: string) => update((item) => ({ ...item, content: item.content + chunk })),
      }
      const answer = demo
        ? await askDemo(value, events, controller.signal)
        : await ask(repo.id, { conversationId, question: value, deep, again: old !== undefined }, events, controller.signal)
      update(() => ({ ...answer, id: answerId }))
    } catch (cause) {
      setAdded((list) => list.filter((item) => item.id !== answerId || (item.content && !old)))
      if (old) setReplaced((ids) => ids.filter((id) => id !== old.id))
      if (!controller.signal.aborted) {
        setError((cause as Error).message)
        setFull(cause instanceof ApiError && cause.startNewChat)
        setLimited(demo !== undefined && cause instanceof ApiError && cause.status === 403)
        if (!old) setQuestion((current) => current || value)
      }
    } finally {
      setBusy(false)
      client.invalidateQueries({ queryKey: [demo ? "demo" : "usage"] })
      // The question moved the day on which the chat is deleted.
      if (!demo) client.invalidateQueries({ queryKey: ["conversations"] })
    }
  }

  return (
    <main className="flex min-w-0 flex-1 flex-col">
      <div
        ref={scroller}
        className="min-h-0 flex-1 overflow-y-auto"
        onScroll={(event) => {
          const box = event.currentTarget
          followsEnd.current = box.scrollHeight - box.scrollTop - box.clientHeight < 80
        }}
      >
        <div className="mx-auto flex w-full max-w-3xl flex-col gap-8 px-4 py-8">
          {loading && <Skeleton className="h-24 w-full" />}
          {saved.isError && (
            <p role="alert" className="text-sm text-destructive">
              {saved.error.message}
            </p>
          )}
          {!loading && !saved.isError && messages.length === 0 && (
            <div className="rise flex flex-col items-start gap-2 pt-10">
              <h1 className="title">Ask about {repo.name}</h1>
              <p className="mb-2 text-sm text-muted-foreground">Type a question, or start with one of these.</p>
              {(demo?.questions ?? EXAMPLES).map((example) => (
                <Button
                  key={example}
                  variant="outline"
                  className="h-auto min-h-8 py-1 text-left whitespace-normal"
                  onClick={() => submit(example)}
                >
                  {example}
                </Button>
              ))}
              {!demo && <IssueForm repo={repo} onSubmit={submit} />}
            </div>
          )}
          {messages.map((message, index) =>
            message.role === "USER" ? (
              <Question key={message.id}>{message.content}</Question>
            ) : (
              <Answer key={message.id} message={message} writing={busy && index === messages.length - 1} />
            )
          )}
          {!demo && !busy && last?.role === "ASSISTANT" && asked?.role === "USER" && (
            <div className="-mt-5 flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
              <Button variant="ghost" size="sm" className="-ml-2.5" onClick={() => submit(asked.content, last)}>
                <RotateCwIcon />
                Answer again
              </Button>
              {last.saved && <span>This was asked before, so the answer was ready</span>}
            </div>
          )}
          {error && !full && !limited && (
            <p role="alert" className="text-sm text-destructive">
              {error}
            </p>
          )}
          {error && full && (
            <div role="alert" className="rise flex flex-wrap items-center gap-4 rounded-xl border p-4">
              <p className="min-w-0 flex-1 text-sm">{error}</p>
              <Button onClick={() => onNewChat(question)}>New chat</Button>
            </div>
          )}
          {limited && <DemoEnded message={error} />}
        </div>
      </div>
      <form
        className="mx-auto flex w-full max-w-3xl items-end gap-2 px-4 pb-3"
        onSubmit={(event) => {
          event.preventDefault()
          submit(question)
        }}
      >
        <Textarea
          className="max-h-40 min-h-10 resize-none"
          rows={1}
          value={question}
          maxLength={demo ? 500 : 4000}
          onChange={(event) => setQuestion(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
              event.preventDefault()
              submit(question)
            }
          }}
          placeholder={`Ask about ${repo.name}`}
          aria-label="Your question"
        />
        {busy ? (
          <Button
            type="button"
            size="icon-lg"
            variant="outline"
            aria-label="Stop"
            title="Stop"
            onClick={() => request.current?.abort()}
          >
            <SquareIcon />
          </Button>
        ) : (
          <Button type="submit" size="icon-lg" disabled={!question.trim() || loading} aria-label="Send" title="Send">
            <ArrowUpIcon />
          </Button>
        )}
      </form>
      <div className="mx-auto w-full max-w-3xl px-4 pb-4 text-sm text-muted-foreground">
        {demo ? (
          <p className="tabular-nums">
            {demo.remaining === 0
              ? "You can ask more questions of your own tomorrow"
              : `You can ask ${demo.remaining} more ${demo.remaining === 1 ? "question" : "questions"} of your own today`}
          </p>
        ) : (
          <label className="flex w-fit items-center gap-2">
            <Switch
              checked={deep}
              disabled={busy}
              onCheckedChange={(value) => {
                setDeep(value)
                localStorage.setItem(DEEP, value ? "on" : "off")
              }}
            />
            Dig deeper: opens more files, for hard questions
          </label>
        )}
      </div>
    </main>
  )
}

function DemoEnded({ message }: { message: string | null }) {
  const { data: user } = useUser()
  return (
    <div role="alert" className="rise flex flex-wrap items-center gap-4 rounded-xl border p-4">
      <p className="min-w-0 flex-1 basis-60 text-sm text-pretty">
        {message} {user ? "You can ask more about your own repos." : "Create a free account to add your own repo."}
      </p>
      <Link href={user ? "/dashboard" : "/signup"} className={buttonVariants()}>
        {user ? "Your repos" : "Sign up"}
      </Link>
    </div>
  )
}
