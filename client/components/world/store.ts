export type Formation = "storm" | "catalogue" | "clusters" | "ask" | "portal" | "tower" | "sphere"

/** Where on the page a formation is shown. It is hidden while its slot has no size. */
export type Stage = { name: Formation; slot: HTMLElement | null }

/** Code from one place in a file, printed on a sheet at the front. */
export type Excerpt = {
  code: string
  startLine: number
  /** First and last line that hold the answer, when that is known. */
  mark?: [number, number]
}

/** What the 3D world shows. The scene reads this on every frame, so changes never re-render React. */
export const world = {
  stages: [] as Stage[],
  /** Position between stages: 1.5 is halfway from the second stage to the third. */
  progress: 0,
  /** Files in the repo being shown. */
  files: 0,
  /** How much of the repo has been read, from 0 to 1. */
  indexed: 1,
  /** An answer is being looked up or written. */
  busy: false,
  /** Files brought to the front, each with an optional label that follows it. */
  matches: 0,
  labels: [] as (HTMLElement | null)[],
  excerpts: [] as Excerpt[],
  /** The file behind each sheet, and the element that names the one under the mouse. */
  links: [] as { text: string; href: string }[],
  tip: null as HTMLElement | null,
  /** Rushes through the portal while leaving for GitHub. */
  warp: false,
}

const listeners = new Set<() => void>()

export function updateWorld(change: Partial<typeof world>) {
  Object.assign(world, change)
  listeners.forEach((listener) => listener())
}

export function onWorldChange(listener: () => void) {
  listeners.add(listener)
  return () => void listeners.delete(listener)
}
