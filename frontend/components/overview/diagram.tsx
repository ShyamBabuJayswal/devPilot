"use client"

import { useMemo, useState } from "react"

import type { Overview, Part, Repo } from "@/lib/api"
import { cn } from "@/lib/utils"
import { curve, layOut, NODE, WIDTH } from "@/components/overview/layout"
import { PathLink } from "@/components/overview/path-link"

/** The parts of a repo and how they connect. Small screens get the same as a list. */
export function Diagram({ repo, overview }: { repo: Repo; overview: Overview }) {
  const { parts, links } = overview
  const [chosen, setChosen] = useState(parts[0].id)
  const { boxes, height } = useMemo(() => layOut(overview), [overview])
  const selected = parts.find(({ id }) => id === chosen) ?? parts[0]
  const lines = links
    .map((link) => ({ ...link, active: link.from === selected.id || link.to === selected.id }))
    // The marked lines are drawn last, so they lie on top.
    .sort((a, b) => Number(a.active) - Number(b.active))

  return (
    <>
      <div className="hidden flex-col gap-6 rounded-xl border bg-background p-8 lg:flex lg:pb-0">
        <div className="relative mx-auto" style={{ width: WIDTH, height }}>
          <svg aria-hidden="true" width={WIDTH} height={height} className="absolute inset-0 overflow-visible">
            <defs>
              {["quiet", "active"].map((name) => (
                <marker
                  key={name}
                  id={`arrow-${name}`}
                  viewBox="0 0 8 8"
                  refX="7"
                  refY="4"
                  markerWidth="8"
                  markerHeight="8"
                  markerUnits="userSpaceOnUse"
                  orient="auto"
                >
                  <path d="M0,0 L8,4 L0,8 z" className={name === "active" ? "fill-link" : "fill-muted-foreground"} />
                </marker>
              ))}
            </defs>
            {lines.map(({ from, to, active }) => (
              <path
                key={`${from}>${to}`}
                d={curve(boxes.get(from)!, boxes.get(to)!)}
                fill="none"
                strokeWidth={active ? 2 : 1}
                markerEnd={`url(#arrow-${active ? "active" : "quiet"})`}
                className={cn("transition-colors", active ? "stroke-link" : "stroke-muted-foreground/50")}
              />
            ))}
          </svg>
          {parts.map((part) => (
            <button
              key={part.id}
              type="button"
              aria-pressed={part.id === selected.id}
              onClick={() => setChosen(part.id)}
              onPointerEnter={() => setChosen(part.id)}
              onFocus={() => setChosen(part.id)}
              style={{ ...NODE, left: boxes.get(part.id)!.x, top: boxes.get(part.id)!.y }}
              className={cn(
                "absolute flex flex-col justify-center gap-1 rounded-lg border px-4 text-left transition-colors outline-none focus-visible:ring-3 focus-visible:ring-ring/50",
                part.id === selected.id ? "border-link bg-muted" : "bg-card"
              )}
            >
              <span className="line-clamp-2 text-sm leading-tight font-medium">{part.name}</span>
              {part.path && (
                <span className="truncate font-mono text-xs text-muted-foreground">{part.path.split("/").at(-1)}</span>
              )}
            </button>
          ))}
        </div>
        {/* Stays in sight while pointing around, and tall enough that the page does not move. */}
        <div className="sticky bottom-0 min-h-40 rounded-b-xl border-t bg-background py-6" aria-live="polite">
          <PartDetails repo={repo} part={selected} overview={overview} />
        </div>
      </div>
      <ul className="flex flex-col divide-y rounded-xl border bg-background px-4 lg:hidden">
        {parts.map((part) => (
          <li key={part.id} className="py-4">
            <PartDetails repo={repo} part={part} overview={overview} />
          </li>
        ))}
      </ul>
    </>
  )
}

function PartDetails({ repo, part, overview }: { repo: Repo; part: Part; overview: Overview }) {
  const name = (id: string) => overview.parts.find((other) => other.id === id)!.name
  const connections = overview.links.filter(({ from, to }) => from === part.id || to === part.id)
  return (
    <div className="grid gap-4 text-sm lg:grid-cols-2 lg:gap-8">
      <div className="flex min-w-0 flex-col items-start gap-1">
        <h3 className="font-medium">{part.name}</h3>
        <p className="text-pretty text-muted-foreground">{part.text}</p>
        {part.path && <PathLink repo={repo} path={part.path} file={part.file} />}
      </div>
      {connections.length > 0 && (
        <ul className="flex min-w-0 flex-col gap-1 text-muted-foreground">
          {connections.map(({ from, to, text }) => (
            <li key={`${from}>${to}`}>
              <span className={cn(from === part.id && "text-foreground")}>{name(from)}</span>{" "}
              {text || "uses"} <span className={cn(to === part.id && "text-foreground")}>{name(to)}</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
