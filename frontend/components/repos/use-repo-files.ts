import { useMemo } from "react"
import { useQuery } from "@tanstack/react-query"

import { api, type Repo } from "@/lib/api"

/** The names and GitHub links of a repo's files, once it has been read. */
export function useRepoFiles(repo: Repo | undefined) {
  const { data } = useQuery({
    queryKey: ["files", repo?.id, repo?.commitSha],
    queryFn: () => api.files(repo!.id),
    enabled: repo?.status === "READY",
    staleTime: Infinity,
  })
  const base = repo && `https://github.com/${repo.owner}/${repo.name}/blob/${repo.commitSha}/`
  return useMemo(
    () =>
      (data ?? []).map(({ path, lines }) => ({
        text: `${path}, ${lines} ${lines === 1 ? "line" : "lines"}`,
        href: base + path.split("/").map(encodeURIComponent).join("/"),
      })),
    [data, base]
  )
}
