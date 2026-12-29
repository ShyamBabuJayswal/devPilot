import { useMemo } from "react"
import { useQuery } from "@tanstack/react-query"

import { api, type Repo, type RepoFile } from "@/lib/api"

/** Where a file or folder of a repo is on GitHub, in the version that was read. */
export function githubUrl(repo: Repo, path: string, file = true) {
  const encoded = path.split("/").map(encodeURIComponent).join("/")
  return `https://github.com/${repo.owner}/${repo.name}/${file ? "blob" : "tree"}/${repo.commitSha}/${encoded}`
}

/** The names and GitHub links of a repo's files, once it has been read. */
export function useRepoFiles(
  repo: Repo | undefined,
  load: (repoId: string) => Promise<RepoFile[]> = api.files
) {
  const { data } = useQuery({
    queryKey: ["files", repo?.id, repo?.commitSha],
    queryFn: () => load(repo!.id),
    enabled: repo?.status === "READY",
    staleTime: Infinity,
  })
  return useMemo(
    () =>
      (data ?? []).map(({ path, lines }) => ({
        text: `${path}, ${lines} ${lines === 1 ? "line" : "lines"}`,
        href: githubUrl(repo!, path),
      })),
    [data, repo]
  )
}
