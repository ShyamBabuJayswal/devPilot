import { useMemo } from "react"

import type { Source } from "@/lib/api"

/** The most files that fit at the front of the 3D view. */
const MAX_IN_FRONT = 3

/** The files behind an answer, for the 3D world. One sheet for each file, even when several parts of it were used. */
export function useFilesInFront(sources: Source[]) {
  return useMemo(
    () =>
      sources
        .filter((source, index, all) => all.findIndex((other) => other.path === source.path) === index)
        .slice(0, MAX_IN_FRONT)
        .map(({ path, startLine, endLine, url, code }) => ({
          text: `${path.split("/").at(-1)}:${startLine}-${endLine}`,
          title: path,
          href: url,
          excerpt: code ? { code, startLine } : undefined,
        })),
    [sources]
  )
}
