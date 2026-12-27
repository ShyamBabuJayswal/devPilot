"use client"

import { useMutation, useQueryClient } from "@tanstack/react-query"
import { ChevronDownIcon } from "lucide-react"

import { api, type AdminUser } from "@/lib/api"
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from "@/components/ui/alert-dialog"
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar"
import { Button } from "@/components/ui/button"
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from "@/components/ui/collapsible"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { toast } from "@/components/ui/toast"
import { cn } from "@/lib/utils"

const compact = new Intl.NumberFormat("en", { notation: "compact", maximumFractionDigits: 1 })
const day = (value: string | null) =>
  value ? new Date(value).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" }) : "Not known"

const PROVIDER = { GITHUB: "GitHub", GOOGLE: "Google", EMAIL: "Email and password" }

/** One line in the list. A click opens who the person is and how much they use DevPilot. */
export function UserRow({ user }: { user: AdminUser }) {
  const client = useQueryClient()
  const options = {
    onSuccess: () => client.invalidateQueries({ queryKey: ["admin"] }),
    onError: (error: Error) => toast.add({ type: "error", title: error.message }),
  }
  const setActive = useMutation({ mutationFn: (active: boolean) => api.setUserActive(user.id, active), ...options })
  const remove = useMutation({ mutationFn: () => api.deleteUser(user.id), ...options })
  const link = useMutation({ mutationFn: () => api.passwordLink(user.id), onError: options.onError })
  const busy = setActive.isPending || remove.isPending
  const provider = PROVIDER[user.provider]
  const identity: [string, React.ReactNode][] = [
    ["Name", user.displayName],
    [user.provider === "GITHUB" ? "GitHub username" : "Email address", user.userName],
    ["Logs in with", provider],
    [user.providerId ? `${provider} ID` : "DevPilot ID", user.providerId ?? user.id],
  ]
  const use: [string, React.ReactNode][] = [
    ["Joined", day(user.createdAt)],
    ["Last login", day(user.lastLoginAt)],
    ["Repos", user.repos],
    ["Questions", user.questions],
    ["Gemini tokens", compact.format(user.geminiTokens)],
    ["OpenAI cost", `$${user.openAiUsd.toFixed(3)}`],
  ]

  return (
    <Collapsible render={<li />}>
      <CollapsibleTrigger className="group flex w-full items-center gap-3 p-4 text-left transition-colors outline-none hover:bg-muted/50 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:ring-inset">
        <Avatar>
          {user.avatarUrl && <AvatarImage src={user.avatarUrl} alt="" />}
          <AvatarFallback>{user.userName.slice(0, 2).toUpperCase()}</AvatarFallback>
        </Avatar>
        <span className="min-w-0 flex-1">
          <span className="block truncate font-medium">{user.displayName}</span>
          <span className="block truncate text-sm text-muted-foreground">{user.userName}</span>
        </span>
        {user.admin && <span className="text-sm text-muted-foreground">Admin</span>}
        {!user.active && <span className="text-sm text-destructive">Deactivated</span>}
        <ChevronDownIcon className="size-4 shrink-0 text-muted-foreground transition-transform group-data-panel-open:rotate-180" />
      </CollapsibleTrigger>
      <CollapsibleContent className="flex flex-col gap-5 px-4 pt-1 pb-5">
        <Facts items={identity} className="sm:grid-cols-2" />
        <Facts items={use} className="grid-cols-2 sm:grid-cols-3 lg:grid-cols-6" />
        {!user.admin && (
          <div className="flex flex-wrap items-center gap-2">
            {user.provider === "EMAIL" && (
              <Button variant="outline" disabled={link.isPending} onClick={() => link.mutate()}>
                Reset password
              </Button>
            )}
            <Button variant="outline" disabled={busy} onClick={() => setActive.mutate(!user.active)}>
              {user.active ? "Deactivate" : "Activate"}
            </Button>
            <AlertDialog>
              <AlertDialogTrigger render={<Button variant="destructive" disabled={busy} />}>Delete</AlertDialogTrigger>
              <AlertDialogContent>
                <AlertDialogHeader>
                  <AlertDialogTitle>Delete {user.displayName}?</AlertDialogTitle>
                  <AlertDialogDescription>
                    Their repos, chats and help messages will be deleted for good. They can sign up again with a new,
                    empty account. To keep them out, deactivate the account instead.
                  </AlertDialogDescription>
                </AlertDialogHeader>
                <AlertDialogFooter>
                  <AlertDialogCancel>Keep</AlertDialogCancel>
                  <AlertDialogAction variant="destructive" onClick={() => remove.mutate()}>
                    Delete
                  </AlertDialogAction>
                </AlertDialogFooter>
              </AlertDialogContent>
            </AlertDialog>
          </div>
        )}
        {link.data && (
          <div className="flex flex-col gap-2">
            <Label htmlFor={`link-${user.id}`}>
              Send this link to {user.displayName}. It works once, for 24 hours.
            </Label>
            <Input
              id={`link-${user.id}`}
              readOnly
              value={link.data.url}
              onFocus={(event) => event.target.select()}
            />
          </div>
        )}
      </CollapsibleContent>
    </Collapsible>
  )
}

function Facts({ items, className }: { items: [string, React.ReactNode][]; className: string }) {
  return (
    <dl className={cn("grid gap-x-4 gap-y-3 text-sm", className)}>
      {items.map(([label, value]) => (
        <div key={label} className="min-w-0">
          <dt className="text-muted-foreground">{label}</dt>
          <dd className="break-words tabular-nums">{value}</dd>
        </div>
      ))}
    </dl>
  )
}
