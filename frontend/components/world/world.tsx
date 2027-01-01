"use client"

import { useEffect, useRef, useState } from "react"
import { PauseIcon, PlayIcon } from "lucide-react"
import { useTheme } from "next-themes"

import type { Colors, WorldScene } from "@/components/world/scene"
import { type Excerpt, type Formation, onWorldChange, updateWorld, world } from "@/components/world/store"
import { cn } from "@/lib/utils"
import { Button } from "@/components/ui/button"

function readColors(): Colors {
  const style = getComputedStyle(document.documentElement)
  const value = (name: string) => style.getPropertyValue(name).trim()
  return {
    background: value("--background"),
    sheet: value("--sheet"),
    text: value("--sheet-text"),
    keyword: value("--sheet-keyword"),
    string: value("--sheet-string"),
    accent: value("--link"),
  }
}

/** Resolves once the page has loaded and has nothing more urgent to do, such as getting a form ready. */
async function pageReady() {
  if (document.readyState !== "complete") {
    await new Promise((resolve) => window.addEventListener("load", resolve, { once: true }))
  }
  await new Promise<void>((resolve) => {
    // Safari has no requestIdleCallback.
    if (window.requestIdleCallback) window.requestIdleCallback(() => resolve(), { timeout: 2000 })
    else setTimeout(resolve, 200)
  })
}

/** The 3D world behind every page. It sits in the root layout, so it carries on when the page changes. */
export function World() {
  const { resolvedTheme } = useTheme()
  const canvas = useRef<HTMLCanvasElement>(null)
  const scene = useRef<WorldScene | null>(null)
  const refresh = useRef(() => {})
  const pausedRef = useRef(false)
  const [paused, setPaused] = useState(false)
  const [canPause, setCanPause] = useState(false)

  useEffect(() => {
    const motion = window.matchMedia("(prefers-reduced-motion: reduce)")
    let cancelled = false
    let cleanUp = () => {}

    // Three.js is large, so it loads after the page can already be used.
    pageReady()
      .then(() => Promise.all([import("@/components/world/scene"), document.fonts.ready]))
      .then(([{ WorldScene }]) => {
        if (cancelled) return
        const current = new WorldScene(canvas.current!, readColors())
        scene.current = current
        const update = () => {
          const shown = world.stages.some((stage) => stage.slot?.getClientRects().length)
          setCanPause(!motion.matches && shown)
          if (motion.matches || pausedRef.current) {
            current.stop()
            current.still()
          } else if (document.hidden) current.stop()
          else current.start()
        }
        const resize = () => {
          current.resize()
          update()
        }
        // Menus and dialogs lie over the world without containing its place on the page.
        const inWorld = ({ target, clientX, clientY }: MouseEvent) =>
          world.stages.some(({ slot }) => {
            const box = slot?.getBoundingClientRect()
            return (
              box &&
              target instanceof Element &&
              target.contains(slot) &&
              clientX > box.left &&
              clientX < box.right &&
              clientY > box.top &&
              clientY < box.bottom
            )
          })
        const aim = (event: PointerEvent) => {
          if (event.pointerType !== "mouse") return
          const changed = current.hover(inWorld(event) ? { x: event.clientX, y: event.clientY } : null)
          if (motion.matches || pausedRef.current) {
            if (changed) current.still()
            return
          }
          current.aim((event.clientX / innerWidth) * 2 - 1, (event.clientY / innerHeight) * 2 - 1)
          current.start(600)
        }
        const click = (event: MouseEvent) => {
          const href = inWorld(event) && current.linkAt(event.clientX, event.clientY)
          if (href) window.open(href, "_blank", "noopener")
        }
        refresh.current = update
        const forget = onWorldChange(update)
        window.addEventListener("resize", resize)
        window.addEventListener("scroll", update, { passive: true })
        window.addEventListener("pointermove", aim, { passive: true })
        window.addEventListener("click", click)
        document.addEventListener("visibilitychange", update)
        motion.addEventListener("change", update)
        update()
        cleanUp = () => {
          forget()
          window.removeEventListener("resize", resize)
          window.removeEventListener("scroll", update)
          window.removeEventListener("pointermove", aim)
          window.removeEventListener("click", click)
          document.removeEventListener("visibilitychange", update)
          motion.removeEventListener("change", update)
          refresh.current = () => {}
          scene.current = null
          current.dispose()
        }
      })
      // Without WebGL the pages still work, just without the picture.
      .catch((error) => console.warn("The 3D background could not start.", error))
    return () => {
      cancelled = true
      cleanUp()
    }
  }, [])

  useEffect(() => {
    // The theme class changes in the same moment, so read the colours one frame later.
    const frame = requestAnimationFrame(() => {
      scene.current?.setColors(readColors())
      refresh.current()
    })
    return () => cancelAnimationFrame(frame)
  }, [resolvedTheme])

  const label = paused ? "Play animation" : "Pause animation"
  return (
    <>
      <canvas
        ref={canvas}
        aria-hidden="true"
        className="pointer-events-none fixed inset-0 -z-10 h-lvh w-full opacity-0"
      />
      {canPause && (
        <Button
          variant="ghost"
          size="icon"
          className="fixed right-3 bottom-3 z-20 text-muted-foreground"
          aria-label={label}
          title={label}
          onClick={() => {
            pausedRef.current = !paused
            setPaused(!paused)
            refresh.current()
          }}
        >
          {paused ? <PlayIcon /> : <PauseIcon />}
        </Button>
      )}
    </>
  )
}

/** Marks the place on a page where the world shows a formation. */
export function WorldSlot({ name, className }: { name: Formation; className?: string }) {
  const slot = useRef<HTMLDivElement>(null)
  useEffect(() => {
    updateWorld({ stages: [{ name, slot: slot.current }], progress: 0, warp: false })
  }, [name])
  return <div ref={slot} aria-hidden="true" className={cn("pointer-events-none", className)} />
}

const LABEL = "absolute top-0 left-0 max-w-64 truncate rounded-md border bg-background px-2 py-1 font-mono text-xs opacity-0"

/** Lets people point at a sheet to see which file it is, and click it to open the file. */
export function WorldFiles({ files }: { files: { text: string; href: string }[] }) {
  const tip = useRef<HTMLDivElement>(null)
  useEffect(() => {
    updateWorld({ links: files, tip: tip.current })
    return () => updateWorld({ links: [], tip: null })
  }, [files])
  return (
    <div aria-hidden="true" className="pointer-events-none fixed inset-0 z-10 overflow-hidden">
      <div ref={tip} className={LABEL} />
    </div>
  )
}

export type FrontFile = { text: string; title?: string; href?: string; excerpt?: Excerpt }

/** Names that follow the files at the front of the world. */
export function WorldLabels({ files }: { files: FrontFile[] }) {
  const box = useRef<HTMLDivElement>(null)
  useEffect(() => {
    updateWorld({
      labels: [...box.current!.children] as HTMLElement[],
      excerpts: files.flatMap(({ excerpt }) => excerpt ?? []),
    })
    return () => updateWorld({ labels: [], excerpts: [] })
  }, [files])
  return (
    <div ref={box} className="pointer-events-none fixed inset-0 z-10 overflow-hidden">
      {files.map(({ text, title, href }, index) =>
        href ? (
          <a
            key={index}
            href={href}
            target="_blank"
            rel="noreferrer"
            title={title}
            className={cn(LABEL, "pointer-events-auto hover:underline")}
          >
            {text}
          </a>
        ) : (
          <span key={index} aria-hidden="true" className={LABEL}>
            {text}
          </span>
        )
      )}
    </div>
  )
}
