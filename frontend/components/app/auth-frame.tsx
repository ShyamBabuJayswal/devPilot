import Link from "next/link"

import { LegalLinks } from "@/components/legal/legal-links"
import { ModeToggle } from "@/components/ui/model-toggle"
import { WorldSlot } from "@/components/world/world"

/** The card in front of the 3D world that every login page uses. */
export function AuthFrame({ title, intro, children }: { title: string; intro: string; children: React.ReactNode }) {
  return (
    <div className="relative flex min-h-dvh flex-1 flex-col px-4 lg:px-12">
      <WorldSlot name="portal" className="fixed inset-0 -z-10" />
      <div className="flex h-14 items-center justify-between">
        <Link href="/" className="font-semibold tracking-tight">
          DevPilot
        </Link>
        <ModeToggle />
      </div>
      <main className="m-auto flex w-full max-w-sm flex-col gap-6 rounded-2xl border bg-background p-6 sm:p-8">
        <div className="rise flex flex-col gap-2">
          <h1 className="title">{title}</h1>
          <p className="text-pretty text-muted-foreground">{intro}</p>
        </div>
        {children}
      </main>
      <LegalLinks className="my-3 self-center rounded-full bg-background px-4 py-1.5" />
    </div>
  )
}
