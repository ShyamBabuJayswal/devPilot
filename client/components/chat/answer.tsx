import Markdown, { type Components } from "react-markdown"
import remarkGfm from "remark-gfm"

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
        <p className="flex items-center gap-2 text-sm text-muted-foreground">
          <Spinner />
          {message.sources.length ? "Reading the code" : "Searching the repo"}
        </p>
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
