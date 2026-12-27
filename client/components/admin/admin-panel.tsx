"use client"

import { useQuery } from "@tanstack/react-query"

import { api } from "@/lib/api"
import { HelpRow } from "@/components/admin/help-row"
import { UserRow } from "@/components/admin/user-row"
import { Skeleton } from "@/components/ui/skeleton"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"

export function AdminPanel() {
  const users = useQuery({ queryKey: ["admin", "users"], queryFn: api.adminUsers })
  const help = useQuery({ queryKey: ["admin", "help"], queryFn: api.helpMessages })
  const usage = useQuery({ queryKey: ["usage"], queryFn: api.usage })
  const open = help.data?.filter((message) => !message.resolved).length ?? 0
  const error = users.error ?? help.error ?? usage.error

  return (
    <main className="mx-auto flex w-full max-w-5xl flex-1 flex-col gap-8 px-4 py-10 lg:py-14">
      <h1 className="title">Admin</h1>
      {error && (
        <p role="alert" className="text-sm text-destructive">
          {error.message}
        </p>
      )}
      <dl className="grid grid-cols-2 gap-x-6 gap-y-5 sm:grid-cols-4">
        <Figure label="Users" value={users.data?.length} />
        <Figure label="Deactivated" value={users.data?.filter((user) => !user.active).length} />
        <Figure
          label="Questions this month"
          value={users.data?.reduce((sum, user) => sum + user.questions, 0).toLocaleString("en")}
        />
        <Figure
          label="OpenAI this month"
          value={usage.data && `$${usage.data.spentUsd.toFixed(2)} of $${usage.data.limitUsd.toFixed(2)}`}
        />
      </dl>
      <Tabs defaultValue="users" className="gap-4">
        <TabsList>
          <TabsTrigger value="users">Users</TabsTrigger>
          <TabsTrigger value="help">Help messages{open > 0 && ` (${open})`}</TabsTrigger>
        </TabsList>
        <TabsContent value="users" className="flex flex-col gap-2">
          {users.isPending && <Skeleton className="h-28 w-full" />}
          {users.data && (
            <ul className="divide-y overflow-hidden rounded-xl border bg-background">
              {users.data.map((user) => (
                <UserRow key={user.id} user={user} />
              ))}
            </ul>
          )}
          <p className="pt-2 text-sm text-muted-foreground">
            Click a user to see their details. Questions, tokens and cost are for this month. Tokens and cost are
            estimates.
          </p>
        </TabsContent>
        <TabsContent value="help" className="flex flex-col gap-2">
          {help.isPending && <Skeleton className="h-28 w-full" />}
          {help.data?.length === 0 && <p className="py-4 text-muted-foreground">No help messages yet.</p>}
          {help.data?.map((message) => (
            <HelpRow key={message.id} message={message} />
          ))}
        </TabsContent>
      </Tabs>
    </main>
  )
}

function Figure({ label, value }: { label: string; value: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-1">
      <dt className="text-sm text-muted-foreground">{label}</dt>
      <dd className="text-xl font-medium tabular-nums">{value ?? <Skeleton className="h-7 w-16" />}</dd>
    </div>
  )
}
