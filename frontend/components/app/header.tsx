"use client"

import { useState } from "react"
import Link from "next/link"
import { LifeBuoyIcon, LogOutIcon, ShieldIcon } from "lucide-react"

import { api, type User } from "@/lib/api"
import { cn } from "@/lib/utils"
import { useUser } from "@/components/app/session"
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar"
import { buttonVariants } from "@/components/ui/button"
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu"
import { ModeToggle } from "@/components/ui/model-toggle"
import { Spinner } from "@/components/ui/spinner"
import { toast } from "@/components/ui/toast"

function AccountMenu({ user }: { user: User }) {
  const [leaving, setLeaving] = useState(false)

  async function signOut() {
    setLeaving(true)
    try {
      await api.logout()
      // A full page load also clears this person's data from memory.
      // eslint-disable-next-line @next/next/no-location-assign-relative-destination
      window.location.assign("/login?signed_out=1")
    } catch (error) {
      setLeaving(false)
      toast.add({ type: "error", title: "Could not sign out", description: (error as Error).message })
    }
  }

  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        aria-label="Your account"
        className="rounded-full outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
      >
        <Avatar>
          {user.avatarUrl && <AvatarImage src={user.avatarUrl} alt="" />}
          <AvatarFallback>{user.userName.slice(0, 2).toUpperCase()}</AvatarFallback>
        </Avatar>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-56">
        <div className="px-2 py-1.5">
          <p className="truncate text-sm font-medium">{user.displayName}</p>
          <p className="truncate text-xs text-muted-foreground">{user.provider === "GITHUB" && "@"}
            {user.userName}
          </p>
        </div>
        <DropdownMenuSeparator />
        {user.admin && (
          <DropdownMenuItem render={<Link href="/admin" />}>
            <ShieldIcon />
            Admin
          </DropdownMenuItem>
        )}
        <DropdownMenuItem render={<Link href="/help" />}>
          <LifeBuoyIcon />
          Help
        </DropdownMenuItem>
        <DropdownMenuItem closeOnClick={false} disabled={leaving} onClick={signOut}>
          {leaving ? <Spinner /> : <LogOutIcon />}
          Sign out
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  )
}

export function Header({ children, floating = false }: { children?: React.ReactNode; floating?: boolean }) {
  const { data: user, isPending } = useUser()

  return (
    <header
      className={cn(
        "flex h-14 shrink-0 items-center gap-3 px-4",
        // Lines up with the page below. A chat has its list at the very edge.
        !children && "lg:px-12",
        floating ? "fixed inset-x-0 top-0 z-20" : "border-b bg-background"
      )}
    >
      <Link href={user ? "/dashboard" : "/"} className="font-semibold tracking-tight">
        DevPilot
      </Link>
      <div className="flex min-w-0 flex-1 items-center gap-2">{children}</div>
      <ModeToggle />
      {user ? (
        <AccountMenu user={user} />
      ) : (
        !isPending && (
          <>
            <Link href="/login" className={buttonVariants({ variant: "ghost" })}>
              Log in
            </Link>
            <Link href="/signup" className={buttonVariants()}>
              Sign up
            </Link>
          </>
        )
      )}
    </header>
  )
}
