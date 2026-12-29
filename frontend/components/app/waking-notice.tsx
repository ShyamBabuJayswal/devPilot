"use client"

import { useSyncExternalStore } from "react"

import { Spinner } from "@/components/ui/spinner"
import { isWaking, onWakingChange } from "@/lib/server-awake"

export function WakingNotice() {
  const waking = useSyncExternalStore(onWakingChange, isWaking, () => false)
  return (
    <div role="status" className="pointer-events-none fixed inset-x-0 bottom-4 z-50 flex justify-center px-4">
      {waking && (
        <p className="rise flex max-w-md items-center gap-3 rounded-lg border bg-popover px-4 py-3 text-sm text-popover-foreground shadow-md">
          <Spinner className="size-4 shrink-0" />
          The server was asleep and is starting again. This usually takes about a minute, and then the page continues by itself.
        </p>
      )}
    </div>
  )
}
