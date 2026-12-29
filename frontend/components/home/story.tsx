"use client"

import { useEffect, useRef } from "react"
import Link from "next/link"

import { cn } from "@/lib/utils"
import { buttonVariants } from "@/components/ui/button"
import { type Formation, updateWorld } from "@/components/world/store"
import { type FrontFile, WorldLabels } from "@/components/world/world"

type Side = "left" | "right" | "full"

const CHAPTERS: { scene: Formation; side: Side; title: string; text: string }[] = [
  {
    scene: "storm",
    side: "right",
    title: "Understand any GitHub repo by asking it questions",
    text: "Paste a link to a public repo and ask in your own words. DevPilot answers from the code and links to the files and lines it used.",
  },
  {
    scene: "catalogue",
    side: "left",
    title: "First it reads the code",
    text: "DevPilot downloads the repo and goes through it file by file. It skips what nobody wrote by hand, such as lock files and build output.",
  },
  {
    scene: "clusters",
    side: "right",
    title: "Then it groups code by meaning",
    text: "Login code sits near login code, even when it is spread over ten folders. You don't need to know what anything is called to find it.",
  },
  {
    scene: "ask",
    side: "left",
    title: "Ask, and the right files come forward",
    text: "Every answer names the files and lines it came from. One click opens them on GitHub, so you can check for yourself.",
  },
  {
    scene: "portal",
    side: "full",
    title: "Which repo do you want to understand?",
    text: "All you need is a GitHub account and a link.",
  },
]

/** An example answer. The code is made up for this picture. */
const FOUND: FrontFile[] = [
  {
    text: "src/auth/token.ts:12-20",
    excerpt: {
      startLine: 12,
      mark: [15, 17],
      code: `export function readToken(raw) {
  const token = decode(raw)

  if (token.expiresAt < Date.now()) {
    throw new SessionExpired()
  }

  return token.userId
}`,
    },
  },
  {
    text: "src/auth/session.ts:3-4",
    excerpt: {
      startLine: 3,
      mark: [3, 4],
      code: `const DAY = 86_400_000
export const SESSION = 7 * DAY`,
    },
  },
  {
    text: "src/api/guard.ts:31-38",
    excerpt: {
      startLine: 31,
      mark: [34, 36],
      code: `async function guard(request) {
  try {
    return readToken(request)
  } catch (error) {
    return redirect("/login")
  }
}
`,
    },
  },
]

const slotStyle: Record<Side, string> = {
  left: "inset-x-0 top-14 h-[44svh] lg:inset-y-14 lg:right-1/2 lg:left-0 lg:h-auto",
  right: "inset-x-0 top-14 h-[44svh] lg:inset-y-14 lg:right-0 lg:left-[46%] lg:h-auto",
  full: "inset-0",
}

export function Story() {
  const main = useRef<HTMLElement>(null)
  const slots = useRef<Partial<Record<Side, HTMLDivElement | null>>>({})

  useEffect(() => {
    const chapters = [...main.current!.children] as HTMLElement[]
    const update = () => {
      const middle = window.innerHeight / 2
      const centres = chapters.map((chapter) => {
        const box = chapter.getBoundingClientRect()
        return box.top + box.height / 2 - middle
      })
      let progress = 0
      for (let index = 0; index < centres.length - 1; index++) {
        const way = -centres[index] / (centres[index + 1] - centres[index])
        // Each picture holds still for a while around the middle of its chapter.
        progress += Math.min(Math.max((way - 0.22) / 0.56, 0), 1)
      }
      updateWorld({ progress })
      chapters.forEach((chapter, index) =>
        chapter.style.setProperty("--shown", String(Math.max(0, 1 - Math.abs(progress - index) * 2.6)))
      )
    }
    updateWorld({
      stages: CHAPTERS.map(({ scene, side }) => ({ name: scene, slot: slots.current[side]! })),
      warp: false,
    })
    update()
    window.addEventListener("scroll", update, { passive: true })
    window.addEventListener("resize", update)
    return () => {
      window.removeEventListener("scroll", update)
      window.removeEventListener("resize", update)
    }
  }, [])

  return (
    <>
      {(["left", "right", "full"] as const).map((side) => (
        <div
          key={side}
          ref={(element) => void (slots.current[side] = element)}
          aria-hidden="true"
          className={cn("pointer-events-none fixed -z-10", slotStyle[side])}
        />
      ))}
      <div className="hidden sm:contents">
        <WorldLabels files={FOUND} />
      </div>
      <main ref={main} className="overflow-x-clip">
        {CHAPTERS.map(({ scene, side, title, text }, index) => {
          const first = index === 0
          const last = index === CHAPTERS.length - 1
          const Title = first ? "h1" : "h2"
          return (
            <section key={scene} className={cn(first || last ? "h-[130svh]" : "h-[170svh]")}>
              <div
                className={cn(
                  "sticky top-0 mx-auto flex h-svh max-w-[88rem] px-6 pt-14 lg:items-center lg:px-12",
                  last ? "items-center justify-center text-center" : "items-end pb-14 lg:pb-0",
                  side === "left" && "lg:justify-end"
                )}
              >
                <div
                  className={cn(
                    "chapter flex flex-col gap-5",
                    last ? "max-w-2xl items-center" : "items-start lg:w-[42%]"
                  )}
                >
                  <Title
                    className={cn(
                      "font-medium tracking-[-0.03em] text-balance",
                      first ? "text-4xl sm:text-6xl xl:text-7xl" : "text-3xl sm:text-5xl"
                    )}
                  >
                    {title}
                  </Title>
                  <p className="max-w-lg text-base text-pretty text-muted-foreground sm:text-lg">{text}</p>
                  {scene === "ask" && (
                    <p className="rounded-xl border bg-muted px-4 py-2">
                      Where do we check if a session has expired?
                    </p>
                  )}
                  {(first || last) && (
                    <div className="flex flex-wrap gap-3">
                      <Link
                        href="/dashboard"
                        className={buttonVariants({ size: "lg", className: "h-12 px-6 text-base" })}
                      >
                        Add a repo
                      </Link>
                      <Link
                        href="/demo"
                        className={buttonVariants({
                          size: "lg",
                          variant: "outline",
                          className: "h-12 px-6 text-base dark:bg-background dark:hover:bg-muted",
                        })}
                      >
                        Try the demo
                      </Link>
                    </div>
                  )}
                </div>
              </div>
            </section>
          )
        })}
      </main>
    </>
  )
}
