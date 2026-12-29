"use client"

import { useState } from "react"

import type { Repo } from "@/lib/api"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"

/** Asks which files to change for an issue. The backend recognises the link and reads the issue. */
export function IssueForm({ repo, onSubmit }: { repo: Repo; onSubmit: (link: string) => void }) {
  const [link, setLink] = useState("")
  const [invalid, setInvalid] = useState(false)
  const example = `https://github.com/${repo.owner}/${repo.name}/issues/`

  return (
    <form
      noValidate
      className="mt-6 flex w-full max-w-xl flex-col gap-2"
      onSubmit={(event) => {
        event.preventDefault()
        const value = link.trim()
        if (/^(https?:\/\/)?(www\.)?github\.com\/[^/\s]+\/[^/\s]+\/issues\/\d+\S*$/i.test(value)) onSubmit(value)
        else setInvalid(true)
      }}
    >
      <label htmlFor="issue-link" className="text-sm font-medium">
        Working on a GitHub issue?
      </label>
      <p className="text-sm text-muted-foreground">Paste its link to see which files you need to change.</p>
      <div className="flex flex-col gap-2 sm:flex-row">
        <Input
          id="issue-link"
          type="url"
          className="bg-background sm:flex-1"
          value={link}
          maxLength={300}
          placeholder={`${example}12`}
          aria-invalid={invalid}
          aria-describedby={invalid ? "issue-error" : undefined}
          onChange={(event) => {
            setLink(event.target.value)
            setInvalid(false)
          }}
        />
        <Button type="submit" variant="outline" disabled={!link.trim()}>
          Find files
        </Button>
      </div>
      {invalid && (
        <p id="issue-error" role="alert" className="text-sm break-words text-destructive">
          This is not a link to an issue. It should look like {example}12
        </p>
      )}
    </form>
  )
}
