/**
 * The free server online goes to sleep when nobody uses it, and needs about a minute to start again. Requests wait for
 * it here, and components/app/waking-notice.tsx tells people why.
 */
const SEEN = "devpilot-server-seen"
/** The server sleeps after 15 minutes without a visit. */
const STAYS_AWAKE_MS = 10 * 60 * 1000
const GIVE_UP_MS = 7 * 60 * 1000
const NOTICE_AFTER_MS = 3000

let waking = false
let running: Promise<boolean> | null = null
const listeners = new Set<() => void>()

export const isWaking = () => waking
export function onWakingChange(listener: () => void) {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

function setWaking(value: boolean) {
  if (waking === value) return
  waking = value
  listeners.forEach((listener) => listener())
}

export function serverSeen() {
  localStorage.setItem(SEEN, String(Date.now()))
}

/** Forgets that the server was awake, so that the next request checks first. */
export function serverMissing() {
  localStorage.removeItem(SEEN)
}

/** Resolves to true when the server is awake, and to false when it does not start. */
export function serverAwake(): Promise<boolean> {
  const age = Date.now() - Number(localStorage.getItem(SEEN) ?? 0)
  if (age >= 0 && age < STAYS_AWAKE_MS) return Promise.resolve(true)
  running ??= wake().finally(() => {
    running = null
  })
  return running
}

async function wake() {
  const start = Date.now()
  const notice = setTimeout(() => setWaking(true), NOTICE_AFTER_MS)
  try {
    while (Date.now() - start < GIVE_UP_MS) {
      try {
        const response = await fetch("/api/health", { cache: "no-store", signal: AbortSignal.timeout(30_000) })
        // The host may answer with a page of its own while the server starts.
        if (response.ok && response.headers.get("x-devpilot") === "awake") {
          serverSeen()
          return true
        }
      } catch {
        // Still starting.
      }
      await new Promise((resolve) => setTimeout(resolve, 3000))
    }
    return false
  } finally {
    clearTimeout(notice)
    setWaking(false)
  }
}
