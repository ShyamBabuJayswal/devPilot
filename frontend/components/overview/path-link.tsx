import { Fragment } from "react"

import type { Repo } from "@/lib/api"
import { githubUrl } from "@/components/repos/use-repo-files"

export function PathLink({ repo, path, file }: { repo: Repo; path: string; file: boolean }) {
  return (
    <a
      href={githubUrl(repo, path, file)}
      target="_blank"
      rel="noreferrer"
      className="font-mono text-xs wrap-anywhere text-link hover:underline"
    >
      {path.split("/").map((name, index) => (
        <Fragment key={index}>
          {index > 0 && (
            <>
              /<wbr />
            </>
          )}
          {name}
        </Fragment>
      ))}
      {!file && "/"}
    </a>
  )
}
