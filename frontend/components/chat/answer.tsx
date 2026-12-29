import Markdown, { type Components } from "react-markdown"
import remarkGfm from "remark-gfm"
import { CheckIcon } from "lucide-react"

import type { Message } from "@/lib/api"
import { cn } from "@/lib/utils"
import { Spinner } from "@/components/ui/spinner"

const components: Components = {
  // Pictures are never loaded: text from a repo could use one to send data to another site.
  img: ({ alt }) => <span>{alt}</span>,
  a: ({ href, children }) => (
    <a href={href} target="_blank" rel="noreferrer">
      {children}
    </a>
  ),
}

export function Question({ children }: { children: string }) {
  return (
    <p className="rise max-w-[85%] self-end rounded-xl bg-muted px-4 py-2 text-sm break-words whitespace-pre-wrap">
      {children}
    </p>
  )
}

export function Answer({ message, writing }: { message: Message; writing: boolean }) {
  return (
    <article className="rise flex min-w-0 flex-col gap-3" aria-busy={writing}>
      {message.content ? (
        <div className={cn("markdown", writing && "writing")}>
          <Markdown remarkPlugins={[remarkGfm]} components={components}>
            {message.content}
          </Markdown>
        </div>
      ) : (
        <div role="status" className="flex flex-col gap-2 text-sm text-muted-foreground">
          {message.steps?.map((step, index) => (
            <p key={index} className="rise flex min-w-0 items-center gap-2">
              <CheckIcon className="size-4 shrink-0" />
              <span className="min-w-0 break-words">{step}</span>
            </p>
          ))}
          <p className="flex items-center gap-2">
            <Spinner />
            {message.sources.length ? "Reading the code" : "Searching the repo"}
          </p>
        </div>
      )}
      {!writing && message.sources.length > 0 && (
        <details className="text-sm">
          <summary className="cursor-pointer text-muted-foreground hover:text-foreground">
            {message.sources.length} code sections searched
          </summary>
          <ul className="mt-2 flex flex-col gap-1">
            {message.sources.map((source) => (
              <li key={`${source.path}:${source.startLine}`}>
                <a
                  href={source.url}
                  target="_blank"
                  rel="noreferrer"
                  className="font-mono text-xs break-all text-link hover:underline"
                >
                  {source.path}:{source.startLine}-{source.endLine}
                </a>
              </li>
            ))}
          </ul>
        </details>
      )}
    </article>
  )
}
