"use client"

import Link from "next/link"
import { useQuery } from "@tanstack/react-query"

import { api } from "@/lib/api"
import { Answer, Question } from "@/components/chat/answer"
import { buttonVariants } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"

export function SharedChat({ token }: { token: string }) {
  const { data: chat, error } = useQuery({ queryKey: ["shared", token], queryFn: () => api.shared(token) })

  if (error) {
    return (
      <main className="flex flex-1 flex-col items-center justify-center gap-4 p-6 text-center">
        <p className="text-sm text-muted-foreground">{error.message}</p>
        <Link href="/" className={buttonVariants({ variant: "outline" })}>
          Go to DevPilot
        </Link>
      </main>
    )
  }
  return (
    <main className="mx-auto flex w-full max-w-3xl flex-1 flex-col gap-8 px-4 py-10">
      {chat ? (
        <>
          <div className="rise flex flex-col gap-2">
            <h1 className="title break-words">{chat.title}</h1>
            <p className="text-sm text-muted-foreground">
              A chat about{" "}
              <a
                href={`https://github.com/${chat.owner}/${chat.name}`}
                target="_blank"
                rel="noreferrer"
                className="text-link hover:underline"
              >
                {chat.owner}/{chat.name}
              </a>
              , shared on {new Date(chat.sharedAt).toLocaleDateString("en", { dateStyle: "long" })}
            </p>
          </div>
          {chat.messages.map((message) =>
            message.role === "USER" ? (
              <Question key={message.id}>{message.content}</Question>
            ) : (
              <Answer key={message.id} message={message} writing={false} />
            )
          )}
          <div className="flex flex-wrap items-center gap-4 border-t pt-6">
            <p className="min-w-0 flex-1 basis-60 text-sm text-pretty text-muted-foreground">
              DevPilot answers questions about any public GitHub repo, and links to the code it used.
            </p>
            <Link href="/demo" className={buttonVariants()}>
              Try the demo
            </Link>
          </div>
        </>
      ) : (
        <Skeleton className="h-40 w-full" />
      )}
    </main>
  )
}
